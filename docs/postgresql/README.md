# PostgreSQL setup

PostgreSQL 17 is the primary database. The schema is managed with **Flyway**; the
migrations live in
[`flowforge-connectors/src/main/resources/db/migration/postgresql`](../../flowforge-connectors/src/main/resources/db/migration/postgresql).

| Migration | Content |
|---|---|
| `V1__baseline.sql` | Execution and step audit, request payload, outbox, execution lease, Cash staging, rejected records, master/audit, load control, output delivery, source registry, simulated FRONT receipts and application users. It consolidates the former hand-applied scripts `001` to `004` and the API's `schema.sql`. |

## Fresh database

Create the database (once):

```sql
CREATE DATABASE flowforge;
```

Configure the process environment (do not commit credentials):

```bash
export FLOWFORGE_DB_PROVIDER=postgresql
export FLOWFORGE_DB_JDBC_URL=jdbc:postgresql://localhost:5432/flowforge
export FLOWFORGE_DB_USER=YOUR_POSTGRES_USER
export FLOWFORGE_DB_PASSWORD=YOUR_POSTGRES_PASSWORD
export FLOWFORGE_RABBITMQ_URI=amqp://guest:guest@localhost:5672
```

Then either start the API, which runs pending migrations on startup, or apply them
without starting anything:

```bash
mvn -N flyway:migrate     # -N: run once, at the repository root
mvn -N flyway:info        # show the applied versions
```

The Cash worker does not run migrations; apply them (or start the API) before starting it.

## Existing database created with the old scripts

Flyway is configured with `baselineOnMigrate=true` and `baselineVersion=0`. On a
database that already has tables but no `flyway_schema_history`, Flyway records a
version 0 baseline and then runs `V1`. Every statement in `V1` is idempotent
(`CREATE ... IF NOT EXISTS`, `ADD COLUMN IF NOT EXISTS`), so it only creates missing
tables and normalizes the execution constraint names (the former `003` upgrade). No
data is changed. Back up the database before the first migration anyway.

`PostgresFlywayMigrationIntegrationTest` checks both paths (empty database and a
database built with the old `001` + `002` scripts) on throwaway databases; the
configured user needs the `CREATEDB` privilege for that test.

## Adding a migration

Add a new `V<n>__<description>.sql` file. Never edit a migration that has already
been applied somewhere: Flyway validates checksums and will refuse to start.

The SQL Server adapter keeps its own scripts under `docs/cash/sql` and `docs/sql`;
they are not managed by Flyway.
