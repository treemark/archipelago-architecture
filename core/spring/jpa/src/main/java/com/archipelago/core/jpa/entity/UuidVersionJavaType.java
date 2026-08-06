package com.archipelago.core.jpa.entity;

import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.type.descriptor.java.UUIDJavaType;
import org.hibernate.type.descriptor.java.VersionJavaType;

import java.util.Comparator;
import java.util.UUID;

/**
 * Hibernate {@link VersionJavaType} for {@link UUID}-typed {@code @Version}
 * columns. Version values are <b>UUIDv7</b> (time-ordered) so that
 * multi-master replication conflict resolvers have a deterministic
 * "last-writer-wins" tie-breaker.
 *
 * <h2>Background</h2>
 *
 * <p>Hibernate 6's {@code EntityVersionMappingImpl} casts the
 * version property's {@code JavaType} to {@link VersionJavaType}. Only
 * {@code IntegerJavaType}, {@code LongJavaType}, {@code ShortJavaType}, and
 * {@code TimestampJavaType} ship as {@code VersionJavaType} subclasses;
 * {@code UUIDJavaType} does not. Using a plain {@code UUID @Version} field
 * on a JPA entity therefore fails at startup with a
 * {@code ClassCastException}.
 *
 * <p>This class is the missing piece: it extends Hibernate's
 * {@link UUIDJavaType} (so all of UUID's bind/extract and
 * {@code getRecommendedJdbcType} behaviour is inherited unchanged) and
 * adds the {@link VersionJavaType} contract that
 * {@code EntityVersionMappingImpl} needs. Total footprint: one field,
 * three methods, ~30 lines.
 *
 * <h2>Why UUIDv7, not UUIDv4 (random)</h2>
 *
 * <p>UUIDv4 (the JDK's {@code UUID.randomUUID()}) is content-free: the
 * bits carry no information about when the UUID was created. That
 * matters in a <b>multi-master replication</b> topology, where two
 * nodes can write to the same row concurrently and a conflict
 * resolver needs a deterministic tie-breaker for "which write wins."
 * With a v4 version column the only tie-breaker is "whatever the
 * database wrote last," which is fragile under clock skew and gives
 * the conflict resolver no information to work with.
 *
 * <p>UUIDv7 fixes this by embedding a 48-bit Unix millisecond
 * timestamp in the high bits plus a synchronized per-instance
 * monotonic counter. The result is a UUID that is
 * <b>lexicographically time-ordered</b>: the "later" UUID is always
 * the "later" write, even across processes and machines (modulo
 * wall-clock skew, which the database's own commit timestamp also
 * reflects). The conflict resolver's tie-breaker becomes
 * {@code MAX(version) GROUP BY row_id} and the comparison is
 * meaningful.
 *
 * <h2>Registration</h2>
 *
 * <p>Reference it directly on the version field:
 *
 * <pre>{@code
 * @Version
 * @JdbcTypeCode(SqlTypes.UUID)
 * @Column(name = "version", nullable = false, updatable = true)
 * private UUID version;
 * }</pre>
 *
 * <p>No per-field {@code @Type(...)} annotation is needed: the
 * {@link UuidVersionTypeContributor} registers this type for the
 * {@code UUID} class in Hibernate's {@code JavaTypeRegistry} at
 * bootstrap, discovered via {@code ServiceLoader}. The
 * {@code @Type} annotation is intentionally absent because the
 * modern {@code org.hibernate.annotations.Type} is typed for
 * {@code Class<? extends UserType<?>>} and rejects a
 * {@code JavaType<UUID>} subclass.
 *
 * <h2>Version semantics</h2>
 *
 * <p>{@link #seed} returns the v7 UUID for a freshly-inserted row
 * whose {@code @Version} field is still {@code null}.
 * {@link #next} returns the v7 UUID for the post-update version.
 * Both go through the same shared {@link #V7} generator, which is
 * {@code TimeBasedEpochGenerator} from
 * {@code com.fasterxml.uuid:java-uuid-generator} -- a thread-safe,
 * per-instance-monotonic generator. Two same-millisecond calls on
 * the same JVM can never collide or go backwards: the library's
 * internal counter increments the entropy tail rather than
 * regenerating it, and the synchronized block prevents lost updates.
 * If a single process generates more than 2^16 UUIDs within one
 * millisecond (collision with a 16-bit entropy tail), the generator
 * throws {@code IllegalStateException} -- a deliberate safety valve.
 *
 * <h2>Comparator</h2>
 *
 * <p>{@link #getComparator()} returns natural UUID ordering (MSB then
 * LSB bits). With v7, the MSB carries the 48-bit timestamp, so the
 * natural-order comparator is exactly "time-then-counter" -- the
 * same ordering the conflict resolver will use. Hibernate uses this
 * only for in-memory detection of stale versions; the authoritative
 * compare still happens at the row level in SQL via the
 * {@code WHERE version = ?} predicate.
 *
 * @see org.hibernate.type.descriptor.java.UUIDJavaType
 * @see org.hibernate.type.descriptor.java.VersionJavaType
 * @see <a href="https://github.com/hibernate/hibernate-orm/issues/7300">hibernate/hibernate-orm#7300</a>
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc9562#name-uuid-version-7">RFC 9562 section 4.4 -- UUIDv7</a>
 */
public class UuidVersionJavaType extends UUIDJavaType implements VersionJavaType<UUID> {

    /**
     * Singleton for callers that want to reference this type by name
     * (e.g. {@code @Type(UuidVersionJavaType.class)}) or for Hibernate's
     * {@code JavaType} registry scan to pick it up automatically.
     */
    public static final UuidVersionJavaType INSTANCE = new UuidVersionJavaType();

    /**
     * Shared, thread-safe UUIDv7 generator. {@link TimeBasedEpochGenerator}
     * is internally synchronized with a per-instance monotonic counter
     * -- if two calls land in the same millisecond, the second call's
     * entropy is incremented rather than regenerated, so subsequent
     * UUIDs are guaranteed to be strictly increasing. The generator is
     * a single instance per JVM; per-call construction would defeat
     * the counter (each fresh instance would see a "new millisecond"
     * and reset its entropy).
     */
    private static final TimeBasedEpochGenerator V7 = Generators.timeBasedEpochGenerator();

    /**
     * Natural UUID ordering. MSB then LSB bits, per {@link UUID#compareTo}.
     * With UUIDv7 the MSB carries the timestamp, so natural order is
     * exactly the time-then-counter ordering the multi-master conflict
     * resolver needs.
     */
    private static final Comparator<UUID> NATURAL_ORDER = Comparator.naturalOrder();

    @Override
    public Comparator<UUID> getComparator() {
        return NATURAL_ORDER;
    }

    /**
     * Initial version value for a freshly-inserted row whose
     * {@code @Version} field is still {@code null}. Returns a fresh
     * UUIDv7 -- a 48-bit Unix millisecond timestamp + a fresh 16-bit
     * random entropy -- matching what
     * {@link org.hibernate.annotations.UuidGenerator} would produce
     * for a non-versioned UUID.
     */
    @Override
    public UUID seed(Long length, Integer precision, Integer scale, SharedSessionContractImplementor session) {
        return V7.generate();
    }

    /**
     * Next version value on update. The generator's monotonic counter
     * ensures strictly increasing UUIDs even within a single
     * millisecond, so two consecutive updates on the same row are
     * guaranteed to produce a strictly greater version UUID -- the
     * property the multi-master conflict resolver depends on.
     */
    @Override
    public UUID next(UUID current, Long length, Integer precision, Integer scale, SharedSessionContractImplementor session) {
        return V7.generate();
    }
}
