# FlowForge ETL

**FlowForge ETL** is a modular ETL application built with Java 21. Its first end-to-end business workflow is **Cash ETL**: ingest a CSV file, validate and classify rows, persist accepted/rejected records, generate a FRONT output file, and track execution state.

This repository currently represents a **first functional Cash MVP / vertical slice**. It is an active development project, not a production-certified platform.

<p align="center">
  <img src="docs/images/flowforge-etl.svg" alt="FlowForge ETL" width="440" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 4.2.0" />
  <img src="https://img.shields.io/badge/PostgreSQL-17-4169E1?logo=postgresql&logoColor=white" alt="PostgreSQL 17" />
  <img src="https://img.shields.io/badge/RabbitMQ-4.x-FF6600?logo=rabbitmq&logoColor=white" alt="RabbitMQ" />
  <img src="https://img.shields.io/badge/React-18-149ECA?logo=react&logoColor=white" alt="React 18" />
  <img src="https://img.shields.io/badge/TypeScript-5-3178C6?logo=typescript" alt="TypeScript" />
</p>

## What works today

- Modular Java 21 / Maven backend with a reusable pipeline engine.
- Cash CSV extraction and validation, including accepted and rejected records.
- Cash persistence, duplicate-load protection by content hash (SHA-256) in load control, and execution/step history.
- FRONT CSV generation and local-filesystem output delivery with delivery metadata and recovery support.
- Asynchronous execution requests through a PostgreSQL outbox and RabbitMQ.
- A long-running Cash worker with execution leases, bounded retry handling, and dead-letter queue routing.
- Spring Boot REST API with Spring Security HTTP Basic authentication.
- ADMIN and VIEWER roles, PostgreSQL-backed users, BCrypt password hashes, and an ADMIN user-management API.
- React + TypeScript dashboard with a URL per view (overview, pipelines, executions, execution detail, results and errors, history with filters, users, sources, FRONT receipts, settings), CSV upload, ADMIN-only user/source management, and Vitest tests. See [docs/frontend.md](docs/frontend.md).

## Online demo

A frontend-only demo with simulated data (no backend, everything runs in the browser) is published on GitHub Pages by `.github/workflows/demo-pages.yml`: see [docs/deployment/demo-github-pages.md](docs/deployment/demo-github-pages.md) (Spanish). The full stack runs with Docker, below.

## Run it with Docker

```bash
cd deploy && cp .env.example .env   # set the passwords
docker compose up -d --build        # http://localhost
```

One command starts PostgreSQL 17, RabbitMQ, the API, the worker and the dashboard, and loads sample data. Deploying it as a public demo on a small VM, with HTTPS and a read-only demo account, is described in [docs/deployment/despliegue-demo.md](docs/deployment/despliegue-demo.md) (Spanish).

## Simulated FRONT receiver

The API includes a local simulated receiver for published Cash output artifacts. `POST /api/front/receipts` accepts a JSON body such as `{"sourceFile":"cash_input.csv"}` and returns a persisted acknowledgement; repeated submissions for the same source file and payload hash return the existing acknowledgement. `GET /api/front/receipts?limit=25` lists recent receipts. Both ADMIN and VIEWER can read receipts; only ADMIN can submit an artifact to the receiver. The dashboard exposes this history under **FRONT receipts / Recepciones FRONT**, including status, record counts, acknowledgement ID and payload SHA-256. Operators can expand a receipt to inspect its metadata, download the exact published CSV artifact, and filter the history by file/Back Office/ACK text, receiver status, or received-date range. This is a simulator only: it does not deliver to an external Back Office or use SFTP.

## First Cash workflow

The current Cash pipeline covers these stages:

1. **Extract** — read the configured CSV fields: `accountCode`, `adjustmentId`, `currency`, and `amount`.
2. **Validate** — classify accepted and rejected rows and retain rejection reasons. Amounts must be numeric and non-negative.
3. **Prepare** — build the configured FRONT CSV output.
4. **Persist** — save staging, rejected rows, master/audit records, load-control state, and pending output-delivery metadata.
5. **Publish** — write the output artifact to the local filesystem and record delivery metadata, including its hash and path.

The pipeline has been exercised locally with mixed-validity, all-validity-boundary, empty/header-only, and malformed-header CSV scenarios. See [test evidence and coverage](docs/testing.md) for the distinction between local manual scenarios, automated tests, and CI evidence.

## Architecture and technology

| Area | Current implementation |
| --- | --- |
| Runtime | Java 21 |
| Build | Maven multi-module |
| API | Spring Boot 4.2.0, Spring MVC, Spring Security |
| Frontend | React 18, TypeScript 5, Vite |
| Primary development database | PostgreSQL 17 |
| Alternative Cash database adapter | SQL Server |
| Messaging | RabbitMQ |
| CSV | Apache Commons CSV |
| SFTP connector | Reusable connector exists; Cash output is not wired to SFTP |

Maven modules:

| Module | Responsibility |
| --- | --- |
| `flowforge-core` | Pipeline model, execution engine, step execution and repository contracts. |
| `flowforge-application` | Use cases around the engine: request contract, outbox dispatch and lease-protected request processing. |
| `flowforge-cash` | Cash pipeline: validation, FRONT output, delivery and recovery, with its PostgreSQL adapters. |
| `flowforge-infra-postgres` | PostgreSQL adapters for the engine and application ports, and the Flyway migrations. |
| `flowforge-infra-rabbitmq` | RabbitMQ consumer/publisher, retry policy and JSON request codec. |
| `flowforge-connectors` | CSV and SFTP connectors. |
| `flowforge-api` | Spring Boot REST API: authentication, upload, request submission and queries. |
| `flowforge-worker` | Spring Boot process without a web server: RabbitMQ consumer, outbox dispatcher and Cash CLIs. |
| `flowforge-infra-sqlserver` | Optional SQL Server adapters, built only with `-Psqlserver`. |
| `frontend` | React dashboard: React Router views over a typed API client. |

See [architecture](docs/architecture.md) and [PostgreSQL setup](docs/postgresql/README.md).

## Security model

- API authentication uses HTTP Basic; passwords are stored as BCrypt hashes.
- Users have one of two roles: `ADMIN` or `VIEWER`.
- `ADMIN` can read executions, upload CSVs, submit executions and administer users.
- `VIEWER` can read execution history, statuses, steps, Cash records and rejected records.
- The first ADMIN is bootstrapped from `FLOWFORGE_ADMIN_USERNAME` and `FLOWFORGE_ADMIN_PASSWORD` when no ADMIN exists. There is no default password; the configured password must be at least 12 characters.
- The API binds to `127.0.0.1:8080` by default. The dashboard keeps its Basic authorization header in memory and requires a new login after refresh.

**Security boundary:** this is a local-development security baseline, not a production identity solution. Keep the API on loopback. Do not expose HTTP Basic over an untrusted network. Public deployment requires HTTPS, a reviewed authentication/session strategy, rate limiting, deployment-grade secrets, and operational controls. The API/worker upload path is filesystem-based and must be shared between processes.

## Quick start

Requirements: JDK 21, Maven, PostgreSQL 17, RabbitMQ, Node.js 20+ and npm.

Apply PostgreSQL schema to a dedicated development database by following [PostgreSQL setup](docs/postgresql/README.md). Configure the environment variables described in [local development setup](docs/development/local-setup.md).

Build and test backend:

```bash
mvn --batch-mode clean verify
```

Run the API (after loading environment variables):

```bash
mvn -pl flowforge-api -am -DskipTests package
java -jar flowforge-api/target/flowforge-api-0.1.0-SNAPSHOT.jar
```

Run the worker in another terminal (it consumes requests and dispatches the outbox):

```bash
mvn -pl flowforge-worker -am -DskipTests package
java -jar flowforge-worker/target/flowforge-worker-0.1.0-SNAPSHOT.jar
```

Run the dashboard:

```bash
cd frontend
npm install
npm run dev
```

Open the Vite URL (normally `http://localhost:5173`) and sign in with an enabled account.

## API overview

- `GET /api/auth/me` — current authenticated identity and roles.
- `GET /api/executions` — paged, filterable execution history; `/statistics` for totals and rejection rate.
- `GET /api/executions/{id}`, `/steps`, `/records?kind=accepted|rejected` — one execution in detail.
- `POST /api/uploads` — ADMIN CSV upload; queues a Cash execution and returns `202` with its `Location`.
- `GET /api/pipelines` — available pipelines and their parameters.
- `GET /api/system/info` — version, database status and outbox backlog.
- `/api/users` — user administration (ADMIN); any user can change their own password.

Errors are returned as RFC 9457 Problem Details. See the complete [REST API reference](docs/api-reference.md).

## Current limitations

- Cash output delivery targets the local filesystem; SFTP publication is not integrated into the Cash pipeline.
- API upload writes to the API host filesystem and passes a path to the worker. Separate hosts need a shared mounted volume or a proper object-storage/file-transfer design.
- Dead-letter inspection/replay and terminal consumer outcome tracking need operational tooling.
- Dashboard and API are a local-development integration, not a deployed production service.
- Production observability, health/readiness, metrics, alerting, backup/restore, retention and deployment automation remain incomplete.

See the [roadmap and release boundaries](docs/roadmap.md).

## Documentation

- [Architecture](docs/architecture.md)
- [Architecture diagram source](docs/diagrams/flowforge-runtime.mmd)
- [Local development setup](docs/development/local-setup.md)
- [REST API reference](docs/api-reference.md)
- [PostgreSQL schema and setup](docs/postgresql/README.md)
- [Legacy SQL Server Cash schema setup](docs/cash/sql/README.md)
- [Testing strategy and evidence](docs/testing.md)
- [Roadmap and release boundaries](docs/roadmap.md)
