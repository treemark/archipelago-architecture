-- V1__init.sql
-- Initial schema for the standalone paginated-table example.
-- Two tables: beach (1) and sea_shell (n), plus a denormalised
-- size_display_order companion column on sea_shell for the Size enum sort.
--
-- Note on the `version` column type: the team initially specified a
-- UUID version column for optimistic locking. Hibernate 6 does NOT
-- support UUID as a @Version type (its EntityVersionMappingImpl
-- requires a VersionJavaType, and only Integer/Long/Short/Timestamp
-- ship with one). The version column is therefore bigint (Long in
-- JPA), with the @Id column as uuid. Re-introducing UUID @Version
-- requires a custom Hibernate JavaType — see
-- dev-log/pagination-table-skeleton.md for the deferred follow-up.

-- pgcrypto provides gen_random_uuid() on Postgres versions older than 13.
-- Postgres 13+ has it natively; the extension call is a no-op there.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE beach (
    id      uuid        PRIMARY KEY,
    version bigint      NOT NULL,
    name    varchar(120) NOT NULL,
    region  varchar(40)  NOT NULL
);

CREATE TABLE sea_shell (
    id                 uuid         PRIMARY KEY,
    version            bigint       NOT NULL,
    species            varchar(80)  NOT NULL,
    color              varchar(40)  NOT NULL,
    size               varchar(10)  NOT NULL,
    -- integer (int4) to match the JPA `Integer` type. JPA's
    -- `ddl-auto: validate` would fail if the column were `smallint`
    -- (int2) on the DB side and `Integer` on the JPA side, even
    -- though both fit the value range.
    size_display_order integer      NOT NULL,
    discovered_at      date         NOT NULL,
    beach_id           uuid         NOT NULL,
    CONSTRAINT fk_sea_shell_beach
        FOREIGN KEY (beach_id) REFERENCES beach (id) ON DELETE RESTRICT
);

-- Indexes for the queries we know we'll write:
--   * beach_id: the join key (any future SeaShell page will filter / sort
--     by beach).
--   * size_display_order: the sort key for the Size enum.
CREATE INDEX idx_sea_shell_beach_id          ON sea_shell (beach_id);
CREATE INDEX idx_sea_shell_size_display     ON sea_shell (size_display_order);
