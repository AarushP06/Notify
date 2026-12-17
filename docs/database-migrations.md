[← Back to README](../README.md)

# Database migrations

Migrations live in
`notify-backend/src/main/resources/db/migration`. Flyway applies them before JPA
initializes, and records checksums in `flyway_schema_history`.

- `V1__initialize_database.sql` deliberately executes only `SELECT 1` to establish
  migration history. NTF-6 defines no business tables or placeholder entities.
- For new migrations use **`V<UTC yyyyMMddHHmmss>__ntf_<ticket>_<description>.sql`**,
  e.g. `V20261203143000__ntf_42_create_obituary_record.sql`.
- Coordinate timestamps in the PR to prevent duplicate versions. Rebase against
  the target branch before merging and ensure each new version is higher than
  all merged migrations. Rename pending, unapplied migrations if needed.
- Never edit, delete or rename a migration already applied to a shared database.
  Add a new migration for corrections; do not use Flyway repair to hide changes.
- Flyway out-of-order execution stays disabled. If a local branch applied a later
  migration, coordinate a forward migration or use a separate local database for
  that branch rather than deleting a shared database.
- Add the migration and matching JPA mappings in the same feature. Hibernate uses
  schema validation; it must not create or update the schema automatically.
- Use only synthetic data. No business schema or seeds are assumed by this ticket.

## NTF-37 search history version

The pending NTF-37 migration is
`V20261216140000__ntf_37_record_staff_notice_searches.sql`, after current main's
NTF-48, NTF-46, NTF-40 and NTF-38 migrations. Its SQL is unchanged.

Before switching an existing local database, inspect `flyway_schema_history` for
the former version `20261214120000`. If it was applied, keep that database intact
and take a backup. The safest approach is a separate local database initialized
with the merged migrations. If local history must be retained, arrange a reviewed
data-only transfer into the new database, preserving search execution IDs and
result references and advancing identity sequences. Do not copy the old Flyway
history, rerun CREATE TABLE statements against existing tables, edit history rows,
or use repair to hide the renamed migration. Shared databases require coordinated
forward migration planning; do not modify their history. Validation stays enabled
and out-of-order execution stays disabled.
