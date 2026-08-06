package com.archipelago.core.jpa.entity;

import org.hibernate.boot.model.TypeContributions;
import org.hibernate.boot.model.TypeContributor;
import org.hibernate.service.ServiceRegistry;

/**
 * Hibernate {@link TypeContributor} that registers
 * {@link UuidVersionJavaType} as the JavaType used for all
 * {@code java.util.UUID}-typed fields in the application.
 *
 * <h2>Why this exists</h2>
 *
 * <p>{@code ArchipelagoEntity} declares its {@code @Version} field as
 * {@code UUID @Version}. Hibernate 6's
 * {@code EntityVersionMappingImpl} does a
 * {@code (VersionJavaType) javaType} cast at startup, and the
 * built-in {@code UUIDJavaType} is not a {@code VersionJavaType},
 * so the cast fails. {@link UuidVersionJavaType} extends
 * {@code UUIDJavaType} and adds the {@code VersionJavaType<UUID>}
 * contract, fixing the cast.
 *
 * <p>But the cast only succeeds if Hibernate actually picks
 * {@code UuidVersionJavaType} for the version field, not its
 * built-in {@code UUIDJavaType}. The default Hibernate registry maps
 * {@code UUID.class} to {@code UUIDJavaType.INSTANCE}, so a plain
 * {@code @JdbcTypeCode(SqlTypes.UUID)} on a UUID field would still
 * route to the un-extended type and the cast would still fail.
 *
 * <p>This contributor overrides the default registration by
 * contributing {@link UuidVersionJavaType#INSTANCE} for the
 * {@code UUID} class. After this runs, every UUID-typed field in
 * the application uses our type. For non-{@code @Version} UUID
 * fields the extra {@code VersionJavaType} methods are simply
 * never called, so the override is invisible to them.
 *
 * <h2>Registration</h2>
 *
 * <p>Discovered via {@code ServiceLoader}. The resource
 * {@code META-INF/services/org.hibernate.boot.model.TypeContributor}
 * ships with this class and lists the FQN of this contributor.
 * Hibernate picks it up automatically during bootstrap; no
 * Spring/Java config is needed.
 */
public class UuidVersionTypeContributor implements TypeContributor {

    @Override
    public void contribute(TypeContributions typeContributions, ServiceRegistry serviceRegistry) {
        // contributeJavaType(JavaType) registers the descriptor by its
        // getJavaType() class (UUID.class for UuidVersionJavaType).
        // This overrides the default UUIDJavaType.INSTANCE registration
        // in Hibernate's JavaTypeRegistry for the UUID class.
        typeContributions.contributeJavaType(UuidVersionJavaType.INSTANCE);
    }
}
