# pagination

End-to-end pagination example spanning BFF, JPA, generator, and React UI.

## Chronology (abbreviated)

- `pagination-end-to-end-plan.md` — original 5-session plan
- `pagination-filter-spec-session-{a,b,c}.md` — filter spec iterations
- `pagination-table-skeleton.md` — JPA table skeleton + sessions 2-4 fixes
- `pagination-class-per-tag-sdk.md` / `-impl.md` — class-per-tag SDK design
- `pagination-java-velocity-generator.md` — JVM-side Velocity generator (replaces Hey API)
- `pagination-generator-swap-plan.md` — plan to swap to the new generator
- `pagination-server-mui-datagrid-validation.md` — DataGrid validation
- `pagination-consumer-react-ui.md` — React consumer
- `pagination-react-ui-dev-task.md` — `dev` / `pnpmDev` Gradle tasks for the example
- `pagination-edit-row-form-dialog.md` — edit-row modal: MUI `<Dialog>` + `core/react/form`'s `<FormField>` dispatcher + RHF `FormProvider`, wire-up between the DataGrid's per-row "Edit" button and the BFF's `PUT /api/seashell/form/{id}` + `FormErrorResponse` / `FormConflictErrorResponse` mapping. Continuation entries cover the cardinality wire-format fix (`@JsonValue` + `@JsonCreator` on `Cardinality.java`) and the NamedValue argument-order fix (reversed `(Size.X.name(), "Display")` calls in `ShellFormMetadata.size`).
- `pagination-core-react-pagination.md` — `useSeashellPage` hook
- `pagination-local-postgres.md` — local Postgres setup
- `pagination-react-ui-bff-dep-fix.md` — BFF dep fix
- `2026-08-22-delete-legacy-apiclientsupport.md` — cleanup of the legacy
  `registerGenerateApiClientTask` path
- `typescript-client-plugin-explicit-bff-deps.md` —
  `archipelago.react-typescript-client`: explicit per-spec
  `producerProject` + `producerTaskName` DSL replacing the
  previous implicit auto-synthesis (which had a chicken-and-egg
  bug on fresh checkouts); deletes the legacy `OpenApiClient*`
  classes that were never wired into any consumer after the
  2026-08-22 swap.
