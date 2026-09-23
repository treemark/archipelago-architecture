-- V2__version_to_uuid.sql
-- Switch the optimistic-locking version column from bigint (Long) to uuid
-- (UUIDv7 via core/spring/jpa's UuidVersionJavaType SPI), and add the
-- auditing columns that the entities inherit from ArchipelagoEntity
-- (`created_at`, `updated_at`). The pagination example's entities now
-- extend ArchipelagoEntity, which declares:
--   * `version` as UUID @Version
--   * `created_at` and `updated_at` as auditing timestamps
-- The original V1 schema only had the `version` column; the auditing
-- columns are new in this migration.
--
-- Why drop + add (not ALTER COLUMN ... TYPE):
--   * The semantics of the version column change: a monotonically-
--     incrementing Long is replaced with a lexicographically-time-
--     ordered UUIDv7. A direct TYPE conversion would be lossy (Long ->
--     UUID requires text intermediation and would produce v4-looking,
--     non-monotonic UUIDs).
--   * A fresh example has no data to backfill — `gen_random_uuid()`
--     is a safe DEFAULT for the version column, and the auditing
--     columns are populated by Spring Data JPA's auditing listener at
--     insert / update time (not by a column DEFAULT).
--   * Real consumers with existing rows would need a per-row backfill
--     migration (assigning UUIDv7 to each existing row before flipping
--     the column type, and backfilling the auditing columns from the
--     row's last-update timestamp) — that is a consumer concern, not
--     this example's.
--
-- See dev-log/pagination-table-skeleton.md "Session 4" for the full
-- rationale and dev-log/core-spring-jpa-skeleton.md "Recommended next
-- steps" #1 for the original task description.

ALTER TABLE beach      DROP COLUMN version;
ALTER TABLE beach      ADD COLUMN version    uuid         NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE beach      ADD COLUMN created_at timestamptz  NOT NULL DEFAULT now();
ALTER TABLE beach      ADD COLUMN updated_at timestamptz  NOT NULL DEFAULT now();

ALTER TABLE sea_shell  DROP COLUMN version;
ALTER TABLE sea_shell  ADD COLUMN version    uuid         NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE sea_shell  ADD COLUMN created_at timestamptz  NOT NULL DEFAULT now();
ALTER TABLE sea_shell  ADD COLUMN updated_at timestamptz  NOT NULL DEFAULT now();
