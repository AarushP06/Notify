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
