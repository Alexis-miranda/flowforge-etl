# Local development setup

This guide describes the current local Cash MVP stack. Use a dedicated development database and synthetic/test CSV data.

## Prerequisites

- JDK 21
- Apache Maven
- PostgreSQL 17 (default development provider)
- RabbitMQ (Docker is suitable for local development)
- Node.js 20+ and npm (dashboard)

SQL Server remains available for the alternative Cash database adapter and its integration-test profile; it is not the default local setup described here.

## Environment

The application does not load `.env` automatically. Export variables or source an untracked local file in your shell. Never commit `.env`, credentials or production data.

Required database variables:

- `FLOWFORGE_DB_JDBC_URL=jdbc:postgresql://localhost:5432/flowforge`
- `FLOWFORGE_DB_USER`
- `FLOWFORGE_DB_PASSWORD`

Required messaging variable (worker only; the API does not connect to RabbitMQ):

- `FLOWFORGE_RABBITMQ_URI`

Optional common variables:

| Variable | Default |
| --- | --- |
| `FLOWFORGE_RABBITMQ_QUEUE` | `flowforge.pipeline.requests` |
| `FLOWFORGE_API_HOST` | `127.0.0.1` |
| `FLOWFORGE_API_PORT` | `8080` |
| `FLOWFORGE_UPLOAD_DIR` | `data/uploads` |
| `FLOWFORGE_OUTPUT_DIR` | `data/output` |
| `FLOWFORGE_BACK_OFFICE_CODE` | `BNYM` |
| `FLOWFORGE_MAX_UPLOAD_BYTES` | `26214400` (25 MiB, also the maximum) |
| `FLOWFORGE_CORS_ALLOWED_ORIGINS` | the Vite dev/preview origins on ports 5173, 5174 and 4173 |
| `FLOWFORGE_DEMO_USERNAME` / `FLOWFORGE_DEMO_PASSWORD` | unset (no shared read-only demo account) |

For the first API startup only, if no ADMIN exists in the database, set:

- `FLOWFORGE_ADMIN_USERNAME`
- `FLOWFORGE_ADMIN_PASSWORD` (at least 12 characters)

The API creates the `flowforge_app_user` table on startup. It creates the initial ADMIN only when no ADMIN exists. There is no built-in/default password. Existing ADMIN credentials are not overwritten by changing the bootstrap environment variables.

## PostgreSQL setup

Create the database:

```sql
CREATE DATABASE flowforge;
```

Apply the Flyway migrations (the API and the worker also apply them on startup):

```bash
mvn -N flyway:migrate
```

See [PostgreSQL setup](../postgresql/README.md) for details, including how an existing database created with the old hand-applied scripts is upgraded. The migrations do not move data from SQL Server.

## Build and automated tests

From the repository root:

```bash
mvn --batch-mode clean verify
```

For a focused API verification:

```bash
mvn -pl flowforge-api -am clean verify
```

The GitHub Actions Maven workflow contains separate verification jobs for SQL Server + RabbitMQ, PostgreSQL persistence, and the frontend production build. Always inspect the run for the exact commit/PR being evaluated; a previous green run is not evidence that a later commit passed.

The tests include unit and integration coverage for pipeline execution, persistence adapters, messaging, API security and frontend compilation. Some infrastructure-dependent test paths require their corresponding database, RabbitMQ or SFTP test service. See [testing evidence](../testing.md).

## Run the API

Load your local environment and package the API:

```bash
set -a
source .env
set +a
mvn -pl flowforge-api -am -DskipTests package
java -jar flowforge-api/target/flowforge-api-0.1.0-SNAPSHOT.jar
```

The API requires PostgreSQL and RabbitMQ to be reachable. Default bind address is `127.0.0.1:8080`.

## Run the Cash worker

In a separate terminal, load the same database and RabbitMQ environment:

```bash
cd /path/to/flowforge-etl
set -a
source .env
set +a
mvn -pl flowforge-worker -am -DskipTests package
java -jar flowforge-worker/target/flowforge-worker-0.1.0-SNAPSHOT.jar
```

The worker is a Spring Boot process without a web server. It consumes execution requests from RabbitMQ and also runs the outbox dispatcher, which publishes the requests the API records in PostgreSQL. Several workers can run at once: the outbox claim and the execution leases keep them from publishing or running the same request twice. Set `FLOWFORGE_DISPATCHER_ENABLED=false` on a worker that should only consume.

The API and the worker must use the same database and have access to the same input/output filesystem paths. The worker reads `FLOWFORGE_UPLOAD_DIR` and `FLOWFORGE_OUTPUT_DIR` too and rejects any request whose input file or output directory lies outside them (symbolic links are resolved first), so set both variables to the same values for both processes. The default queue is `flowforge.pipeline.requests`.

## Run everything with Docker Compose

`deploy/docker-compose.yml` starts PostgreSQL, RabbitMQ, the API, the worker and the dashboard (served by Caddy, which also proxies `/api`) and loads three sample CSVs:

```bash
cd deploy
cp .env.example .env   # fill in the passwords
docker compose up -d --build
```

Open `http://localhost` (or the `HTTP_PORT` you set). The public-demo deployment guide, in Spanish, is [docs/deployment/despliegue-demo.md](../deployment/despliegue-demo.md).

## Run the dashboard

```bash
cd frontend
npm install
npm run dev
```

Open the Vite URL (normally `http://localhost:5173`). The dashboard API base defaults to `http://127.0.0.1:8080`; override it with `VITE_API_BASE_URL` before starting Vite if required.

Sign in with an enabled ADMIN or VIEWER account. Authentication is held in browser memory; refreshing the page requires signing in again. Every view has its own URL (`/executions/{id}`, `/history?status=FAILED`, …). ADMIN also sees Sources and Users and can upload CSV files; VIEWER is read-only and can change their own password under Settings.

Test and build the frontend:

```bash
npm test          # Vitest, once
npm run test:watch
npm run build
```

How the frontend is organised is described in [frontend.md](../frontend.md).

## Local CSV upload and filesystem boundary

The dashboard uploads raw CSV bytes to the API. The API stores the file under `FLOWFORGE_UPLOAD_DIR`, then enqueues the absolute path for the worker. The worker must be able to read that exact path and write to `FLOWFORGE_OUTPUT_DIR`.

For the single-machine development setup, API and worker can use the same local paths. For separate hosts, mount a shared filesystem or implement an explicit object-storage/file-transfer mechanism. Do not assume a path on the API host exists on the worker host.

The API upload endpoint is ADMIN-protected and limited to 25 MiB. Uploaded files and output artifacts are retained; clean them up only under an explicit local data-retention procedure. Do not expose the local development API to an untrusted network.

## Cash CLI and recovery

The command-line tools live in `flowforge-worker` and use the `FLOWFORGE_DB_*` variables to reach PostgreSQL.

CLI entry point: `com.flowforge.etl.worker.cli.CashPipelineCli`.

Arguments:

```text
<input.csv> <backOfficeCode> <outputDir> [columns] [sourceFile]
```

Example:

```bash
mvn -pl flowforge-worker org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.flowforge.etl.worker.cli.CashPipelineCli \
  -Dexec.args="cash-input.csv BNYM ./output accountCode,currency,amount cash-delivery-2026-11-21.csv"
```

Use a unique `sourceFile` identifier for each distinct input batch; reusing an identifier already registered by load control is treated as a duplicate load.

Recovery entry point: `com.flowforge.etl.worker.cli.CashOutputRecoveryCli`. It retries pending local output deliveries using persisted delivery state in PostgreSQL. (Before this change it only worked against SQL Server.)

## Worker tuning

| Variable | Default |
| --- | --- |
| `FLOWFORGE_WORKER_ID` | Generated unique process identifier |
| `FLOWFORGE_WORKER_PREFETCH` | `1` |
| `FLOWFORGE_WORKER_LEASE_SECONDS` | `90` |
| `FLOWFORGE_WORKER_LEASE_RENEWAL_SECONDS` | `20` |
| `FLOWFORGE_WORKER_MAX_RETRIES` | `3` (additional retries) |
| `FLOWFORGE_WORKER_RETRY_DELAY_MILLIS` | `30000` |
| `FLOWFORGE_WORKER_RETRY_CONFIRM_TIMEOUT_MILLIS` | `5000` |
| `FLOWFORGE_RABBITMQ_RETRY_QUEUE` | `<main-queue>.retry` |
| `FLOWFORGE_RABBITMQ_DEAD_LETTER_QUEUE` | `<main-queue>.dead` |
| `FLOWFORGE_DISPATCHER_ENABLED` | `true` |
| `FLOWFORGE_DISPATCH_BATCH_SIZE` | `50` |
| `FLOWFORGE_DISPATCH_INTERVAL_MILLIS` | `1000` |
| `FLOWFORGE_DISPATCH_CLAIM_SECONDS` | `60` |
| `FLOWFORGE_DISPATCH_PUBLISH_CONFIRM_TIMEOUT_MILLIS` | `5000` |

Retries use a bounded fixed delay, not exponential backoff. Inspect execution state and side effects before manually replaying a dead-lettered request.
