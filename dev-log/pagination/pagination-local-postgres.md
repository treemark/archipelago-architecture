# Pagination example — local Postgres (docker compose)

## Summary

Added a `docker-compose.yaml` to `examples/seashell-island/` so the
spring-service can be run with `./gradlew ... :bootRun` against a
real Postgres on `localhost:5432` without depending on Testcontainers
(which is reserved for the integration test path). The compose
service mirrors the Testcontainers configuration used in
`ExampleApplicationIT`: `postgres:16-alpine`, with
`POSTGRES_USER=postgres`, `POSTGRES_PASSWORD=postgres`, and
`POSTGRES_DB=seashell_island_example`. These defaults exactly match the
fallback values in
`spring-service/src/main/resources/application.yml`
(`POSTGRES_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD`), so `bootRun`
connects with no env-var overrides.

A named volume (`seashell_island_example_pgdata`) backs
`/var/lib/postgresql/data` so schema and seed data survive
`docker compose down`. `docker compose down -v` drops the volume for
a clean reset. A `pg_isready`-based `healthcheck` is included so
`docker compose up` waits for Postgres to accept connections before
returning.

The example README gained a short "Local Postgres (docker compose)"
subsection documenting the up/down commands and reiterating that the
integration tests do not use this compose service. No code or
framework conventions changed — this is a developer-experience
convenience only, consistent with the "examples are not deployed"
rule in `examples/README.md`.

## Recommended next steps

- Verify the round-trip locally: `docker compose up -d`, then
  `./gradlew :examples:seashell-island:spring-service:bootRun`, hit
  `GET /actuator/health` and `GET /api/hello`, then `docker compose
  down -v` for a clean teardown.
- When the `SeaShellController` / paginated endpoint lands in a
  follow-up session, no compose changes should be needed; the URL +
  credentials are already pinned.
- (Optional) add a one-liner to `atoll-spring-service/` if/when a
  similar local-dev convenience is wanted there. Out of scope for
  this session.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `examples/seashell-island/docker-compose.yaml` | 2026-08-08 11:42 | New: single `postgres:16-alpine` service on port 5432, with env vars + DB name matching `application.yml`; named volume + healthcheck. |
| `examples/seashell-island/README.md` | 2026-08-08 11:42 | Appended "Local Postgres (docker compose)" subsection with up/down commands and a note that integration tests still use Testcontainers. |
| `dev-log/pagination/pagination-local-postgres.md` | 2026-08-08 11:42 | New dev-log entry per AGENTS.md §5. |
