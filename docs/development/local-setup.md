# Local development setup

## Prerequisites

- JDK 21
- Apache Maven
- Node.js 20 or newer and npm (for the dashboard)
- SQL Server and RabbitMQ for the full asynchronous workflow

## Environment variables

Configure database settings in the process environment:

- `FLOWFORGE_DB_JDBC_URL`
- `FLOWFORGE_DB_USER`
- `FLOWFORGE_DB_PASSWORD`

The repository's `.env.example` lists expected variable names and a local-development JDBC URL. Java does not load `.env` files automatically; export the variables or use an environment-loading mechanism before starting an application. Never commit a real `.env` file or credentials.

For the asynchronous worker and API, also configure:

- `FLOWFORGE_RABBITMQ_URI`

For the API's first startup, set an initial administrator account in your local shell environment or untracked `.env` file (never commit it):

- `FLOWFORGE_ADMIN_USERNAME`
- `FLOWFORGE_ADMIN_PASSWORD` (at least 12 characters)

The API creates its `flowforge_app_user` table if it does not exist and bootstraps this ADMIN only when no ADMIN account exists. There is no built-in/default password. After startup, an ADMIN can create VIEWER accounts through `POST /api/users`.

The API now uses Spring Boot and Spring Security HTTP Basic. The dashboard displays a login screen; credentials are held in memory and must be entered again after a browser refresh. ADMIN can upload and enqueue CSV jobs; VIEWER is read-only.

The API and worker must use the same RabbitMQ queue configuration. The default queue is `flowforge.pipeline.requests`.

## SQL Server

The Cash workflow expects a database named `FlowForgeETL_Dev`. Create the database, then follow the ordered schema instructions in [the Cash SQL setup guide](../cash/sql/README.md).

Use a dedicated development/test database for integration tests. Review existing table definitions before applying schema changes to a database containing business data.

## Build and tests

Run backend verification from the repository root:

```bash
mvn --batch-mode clean verify
```

The GitHub Actions workflow provisions disposable SQL Server and RabbitMQ services, initializes the database schema, runs Maven verification, and builds the dashboard.

- Unit and filesystem-based integration tests do not require external services.
- SQL Server integration tests run when the database environment variables are configured.
- RabbitMQ/SQL Server asynchronous integration tests also require `FLOWFORGE_TEST_RABBITMQ_URI`; they are skipped when it is absent.
- SFTP integration tests require a separately configured test SFTP server; otherwise, they are skipped.

## Run the dashboard

```bash
cd frontend
npm install
npm run dev
```

On Windows PowerShell, if script execution policy blocks `npm.ps1`, use:

```powershell
npm.cmd install
npm.cmd run dev -- --host 127.0.0.1
```

Build the frontend:

```bash
npm run build
```

## Run the Cash CLI

Entry point: `com.flowforge.etl.cash.cli.CashPipelineCli`.

Arguments:

```text
<input.csv> <backOfficeCode> <outputDir> [columns] [sourceFile]
```

Example:

```bash
java com.flowforge.etl.cash.cli.CashPipelineCli \
  cash-input.csv BNYM ./output accountCode,currency,amount cash-delivery-2026-11-21.csv
```

Configure SQL Server before running. Use a unique `sourceFile` identifier for each distinct input batch; reusing an identifier already registered by load control is treated as a duplicate load.

Recovery entry point: `com.flowforge.etl.cash.cli.CashOutputRecoveryCli`. It retries pending local output deliveries recorded in SQL Server.

## Run the worker and API

Worker entry point: `com.flowforge.etl.cash.worker.CashPipelineWorker`.

API entry point: `com.flowforge.etl.api.FlowForgeApiApplication` (Spring Boot).

Start the API from the repository root in a separate terminal after loading the environment:

```bash
set -a
source .env
set +a
mvn -pl flowforge-api -am -DskipTests package
java -jar flowforge-api/target/flowforge-api-0.1.0-SNAPSHOT.jar
```

Both require the database environment variables and `FLOWFORGE_RABBITMQ_URI`. The API additionally requires an initial `FLOWFORGE_ADMIN_USERNAME` and `FLOWFORGE_ADMIN_PASSWORD` only when no ADMIN account exists. The API binds to `127.0.0.1:8080` by default. Start the dashboard with `npm run dev`; sign in using the bootstrap ADMIN credentials. The API uses a scheduled outbox dispatcher to publish requests to RabbitMQ; the worker consumes those requests and runs the Cash pipeline.

The API's JSON execution endpoint carries an input-file path. The dashboard upload endpoint first writes the CSV to disk, then enqueues that path. The path must be readable by the worker, and the worker must have access to the output directory. For separate hosts, use a shared filesystem or an explicit file-transfer mechanism. A producer's local path is not automatically available to a remote worker.

See [the API reference](../api-reference.md) for endpoints and request format.

## Local dashboard CSV upload

The dashboard uses `http://127.0.0.1:8080` by default; set `VITE_API_BASE_URL` before starting Vite to override it. The API accepts a raw CSV body at `POST /api/uploads`, with the URL-encoded original filename in the `X-File-Name` header.

For a local API and worker on the same Mac, configure the same working directory and these optional paths in both processes:

- `FLOWFORGE_UPLOAD_DIR` (default `data/uploads`)
- `FLOWFORGE_OUTPUT_DIR` (default `data/output`)
- `FLOWFORGE_BACK_OFFICE_CODE` (default `BNYM`)

The API writes the uploaded CSV to the upload directory and enqueues its absolute path. The worker must see that exact path. This local upload endpoint is unauthenticated and must remain bound to loopback; do not expose it to a network or upload sensitive production data.

## Worker configuration

| Variable | Default |
| --- | --- |
| `FLOWFORGE_RABBITMQ_QUEUE` | `flowforge.pipeline.requests` |
| `FLOWFORGE_WORKER_ID` | Generated unique process identifier |
| `FLOWFORGE_WORKER_PREFETCH` | `1` |
| `FLOWFORGE_WORKER_LEASE_SECONDS` | `90` |
| `FLOWFORGE_WORKER_LEASE_RENEWAL_SECONDS` | `20` |
| `FLOWFORGE_WORKER_MAX_RETRIES` | `3` (initial attempt not included) |
| `FLOWFORGE_WORKER_RETRY_DELAY_MILLIS` | `30000` |
| `FLOWFORGE_WORKER_RETRY_CONFIRM_TIMEOUT_MILLIS` | `5000` |
| `FLOWFORGE_RABBITMQ_RETRY_QUEUE` | `<main-queue>.retry` |
| `FLOWFORGE_RABBITMQ_DEAD_LETTER_QUEUE` | `<main-queue>.dead` |
| `FLOWFORGE_RABBITMQ_DEAD_LETTER_EXCHANGE` | Unset |

The worker uses bounded fixed-delay retries, not exponential backoff. Inspect SQL execution state and side effects before manually replaying a dead-lettered request.
