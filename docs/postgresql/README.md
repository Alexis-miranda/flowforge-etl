# PostgreSQL setup

PostgreSQL is the default development provider. Create the database first:

```sql
CREATE DATABASE flowforge;
```

Then connect to `flowforge` and apply the migrations in order:

```bash
psql -h localhost -p 5432 -U YOUR_POSTGRES_USER -d flowforge -v ON_ERROR_STOP=1 -f docs/postgresql/001-request-outbox.sql
psql -h localhost -p 5432 -U YOUR_POSTGRES_USER -d flowforge -v ON_ERROR_STOP=1 -f docs/postgresql/002-cash-schema.sql
```

Apply the simulated FRONT receiver schema after the Cash schema:

```bash
psql -h localhost -p 5432 -U YOUR_POSTGRES_USER -d flowforge -v ON_ERROR_STOP=1 -f docs/postgresql/004-front-simulator.sql
```

Configure the process environment (do not commit credentials):

```bash
export FLOWFORGE_DB_PROVIDER=postgresql
export FLOWFORGE_DB_JDBC_URL=jdbc:postgresql://localhost:5432/flowforge
export FLOWFORGE_DB_USER=YOUR_POSTGRES_USER
export FLOWFORGE_DB_PASSWORD=YOUR_POSTGRES_PASSWORD
export FLOWFORGE_RABBITMQ_URI=amqp://guest:guest@localhost:5672
```

Both the REST API and Cash worker use the same provider selection and repository contracts. The SQL Server adapter remains available with `FLOWFORGE_DB_PROVIDER=sqlserver` and its SQL Server JDBC URL.

The PostgreSQL scripts are the PostgreSQL equivalents of the existing execution, step-audit, outbox, lease, and Cash business schemas. The original SQL Server scripts remain unchanged. These scripts use `CREATE TABLE IF NOT EXISTS`; they are intended for a fresh PostgreSQL database and do not migrate data from SQL Server. Back up and migrate business data separately before switching an existing installation.

For local verification, run `mvn --batch-mode clean verify` from the repository root. PostgreSQL integration verification should use a dedicated test database, not production data.
