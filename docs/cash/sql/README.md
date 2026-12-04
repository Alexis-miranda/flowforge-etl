# Cash database setup

**PostgreSQL is the default development provider for the current Cash MVP.** For a fresh local PostgreSQL database, follow [PostgreSQL setup](../../postgresql/README.md) and apply the Flyway migrations.

The SQL Server scripts in this directory remain available for the alternative/legacy SQL Server Cash adapter. They are not required for the default PostgreSQL setup and do not migrate data between database engines.

## PostgreSQL (default)

1. Create a dedicated database named `flowforge`.
2. Run `mvn -N flyway:migrate` from the repository root, or start the API, which applies the migrations on startup.

See [PostgreSQL setup](../../postgresql/README.md) for connection variables and commands.

## SQL Server alternative

The legacy Cash workflow expects a database named `FlowForgeETL_Dev`. Create it separately, then execute the following scripts in order:

1. `01-cash-staging-schema.sql`
2. `03-cash-rejected-schema.sql`
3. `04-cash-master-audit-schema.sql`
4. `05-cash-load-control-schema.sql`
5. `06-cash-output-delivery-schema.sql`
6. `07-etl-execution-schema.sql`
7. `../../sql/07-etl-execution-lease-independent-schema.sql`
8. `08-cash-output-artifact-metadata.sql`
9. `../../sql/05-pipeline-step-execution-schema.sql`
10. `../../sql/06-pipeline-request-outbox-schema.sql`

The optional `02-cash-reconciliation-schema.sql` creates reconciliation tables; the first Cash workflow does not use them.

These scripts serve the optional `flowforge-infra-sqlserver` module, which is built only with `mvn -Psqlserver verify`. The API and the worker do not use SQL Server: they are wired to PostgreSQL. The module's integration tests read the SQL Server JDBC URL, username and password from `FLOWFORGE_DB_JDBC_URL`, `FLOWFORGE_DB_USER` and `FLOWFORGE_DB_PASSWORD`. Example local-only JDBC URL:

```text
jdbc:sqlserver://localhost:1433;databaseName=FlowForgeETL_Dev;encrypt=true;trustServerCertificate=true
```

For shared/production environments, configure trusted TLS certificates and do not bypass certificate validation.

## Safety

Use a dedicated development/test database. Review existing table definitions before applying schema changes to a database containing business data. Never commit credentials. The SQL Server scripts are repeatable for their intended schema, but they are not a data migration from PostgreSQL.
