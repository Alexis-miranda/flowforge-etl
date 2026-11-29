# FlowForge ETL

**FlowForge ETL** is a modular ETL application built with Java 21. Its first end-to-end business workflow is **Cash ETL**: ingest a CSV file, validate and classify rows, persist accepted and rejected records, generate a FRONT output file, and track execution state.

> **Project status:** first functional Cash MVP / vertical slice. This is an active development project, not a production-certified platform. The latest security and PostgreSQL integration work is under review in [Pull Request #47](https://github.com/Alexis-miranda/flowforge-etl/pull/47) and has not yet been merged into `main`.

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

## What the MVP includes

- Modular Java 21 / Maven backend with a reusable pipeline engine.
- Cash CSV extraction and validation, separating accepted and rejected records with rejection reasons.
- Cash persistence, load-control / duplicate-load protection, and execution / step history.
- FRONT CSV generation and local-filesystem output delivery with delivery metadata and recovery support.
- Asynchronous execution requests through a PostgreSQL outbox and RabbitMQ.
- Cash worker with execution leases, bounded retry handling, and dead-letter queue routing.
- Spring Boot REST API with Spring Security HTTP Basic authentication.
- PostgreSQL-backed users, BCrypt password hashes, and `ADMIN` / `VIEWER` roles.
- React + TypeScript dashboard with login/logout, execution views, CSV upload, and an ADMIN-only user-management screen.

## Cash workflow

1. **Extract** — read CSV fields such as `accountCode`, `adjustmentId`, `currency`, and `amount`.
2. **Validate** — classify accepted and rejected rows and retain rejection reasons.
3. **Prepare** — build the configured FRONT CSV output.
4. **Persist** — save staging, rejected rows, master/audit records, load-control state, and output-delivery metadata.
5. **Publish** — write the output artifact to the local filesystem and record delivery metadata.

## Architecture and technology

| Area | Implementation |
| --- | --- |
| Runtime | Java 21 |
| Build | Maven multi-module |
| API | Spring Boot 4.2.0, Spring MVC, Spring Security |
| Frontend | React 18, TypeScript 5, Vite |
| Primary development database | PostgreSQL 17 |
| Alternative Cash database adapter | SQL Server |
| Messaging | RabbitMQ |
| CSV | Apache Commons CSV |
| SFTP | Reusable connector; Cash output is not yet wired to SFTP |

Maven modules:

| Module | Responsibility |
| --- | --- |
| `flowforge-core` | Pipeline model, execution engine, step execution and repository contracts. |
| `flowforge-connectors` | CSV, database and SFTP adapters. |
| `flowforge-cash` | Cash pipeline, persistence, CLI, worker and output recovery. |
| `flowforge-messaging` | Request contracts, RabbitMQ publisher/consumer, retry and outbox abstractions. |
| `flowforge-api` | Authenticated REST API, upload, request submission and query endpoints. |
| `frontend` | React dashboard and user administration interface. |

## Security model

- API authentication uses HTTP Basic; passwords are stored as BCrypt hashes.
- `ADMIN` can read executions, upload CSVs, submit executions and administer users.
- `VIEWER` has read-only access to execution and Cash result information.
- The first ADMIN is bootstrapped from `FLOWFORGE_ADMIN_USERNAME` and `FLOWFORGE_ADMIN_PASSWORD` when no ADMIN exists. There is no default password; the configured password must be at least 12 characters.
- The API binds to `127.0.0.1:8080` by default. The dashboard keeps its authorization header in memory and requires login again after refresh.

**Security boundary:** this is a local-development security baseline, not a production identity solution. Keep the API on loopback. Do not expose HTTP Basic over an untrusted network. Public deployment requires HTTPS, a reviewed authentication/session strategy, rate limiting, deployment-grade secrets, and operational controls.

## Quick start

Requirements: JDK 21, Maven, PostgreSQL 17, RabbitMQ, Node.js 20+ and npm.

Build and test the backend:

```bash
mvn --batch-mode clean verify
```

Package and run the API after configuring the required environment variables:

```bash
mvn -pl flowforge-api -am -DskipTests package
java -jar flowforge-api/target/flowforge-api-0.1.0-SNAPSHOT.jar
```

Run the Cash worker in another terminal:

```bash
mvn -pl flowforge-cash org.codehaus.mojo:exec-maven-plugin:3.5.0:java \
  -Dexec.mainClass=com.flowforge.etl.cash.worker.CashPipelineWorker
```

Run the dashboard:

```bash
cd frontend
npm install
npm run dev
```

The Vite development URL is normally `http://localhost:5173`.

## Current limitations

- Cash output delivery targets the local filesystem; SFTP publication is not integrated into the Cash pipeline.
- API upload writes to the API host filesystem and passes a path to the worker. Separate hosts need shared storage or an object-storage/file-transfer design.
- The outbox dispatcher is a single-process polling loop; multi-instance atomic claiming is not implemented.
- Dead-letter inspection/replay and terminal consumer outcome tracking need operational tooling.
- Production observability, health/readiness, metrics, alerting, backup/restore, retention and deployment automation remain incomplete.

## Documentation

- [Architecture](docs/architecture.md)
- [Local development setup](docs/development/local-setup.md)
- [REST API reference](docs/api-reference.md)
- [Roadmap and release boundaries](docs/roadmap.md)

For the latest implementation details and security work, see [Pull Request #47](https://github.com/Alexis-miranda/flowforge-etl/pull/47).
