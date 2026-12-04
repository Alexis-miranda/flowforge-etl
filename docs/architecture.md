# FlowForge ETL architecture

## Scope and maturity

FlowForge is a modular ETL application. The first implemented business vertical slice is Cash ETL. The current local-development runtime combines a React dashboard, Spring Boot REST API, PostgreSQL, RabbitMQ and a separately running Cash worker.

The default development persistence provider is PostgreSQL. A SQL Server adapter remains available for the Cash pipeline, but the authenticated Spring Boot API configuration and user store currently use PostgreSQL.

**Related references:** [runtime architecture diagram](diagrams/flowforge-runtime.mmd) · [testing strategy and evidence](testing.md)

## Runtime components

| Component | Responsibility |
| --- | --- |
| React + TypeScript dashboard | Login, execution views, CSV upload, and ADMIN user management. |
| Spring Boot API | Authenticates requests, enforces roles, accepts uploads/submissions, persists requests, exposes execution queries. |
| PostgreSQL | User accounts, execution history, step history, request outbox, leases, Cash staging/rejected/master/load-control/output-delivery data. |
| RabbitMQ | Durable request queue, retry queue and dead-letter queue. |
| Cash worker | Consumes queued requests, acquires a lease, runs the Cash pipeline and records results. |
| Local filesystem | Uploaded source CSVs and generated FRONT output artifacts. |

## End-to-end request flow

1. An ADMIN signs in to the dashboard using HTTP Basic credentials.
2. The dashboard uploads a CSV to `POST /api/uploads` or submits a request to `POST /api/executions`.
3. The API validates the request. For uploads, it writes the CSV to `FLOWFORGE_UPLOAD_DIR` and submits the resulting path.
4. The API stores the execution request and an outbox message in PostgreSQL.
5. The outbox dispatcher polls pending messages and publishes them to RabbitMQ.
6. The Cash worker consumes the message, acquires/renews an execution lease and invokes the Cash pipeline.
7. The pipeline extracts and validates rows, persists accepted/rejected/audit data, and prepares output delivery.
8. The delivery process writes the FRONT CSV artifact to the configured local output directory and records delivery metadata.
9. The dashboard reads execution state, step history and Cash result details from the API.

The API does not execute ETL steps in the HTTP request thread. RabbitMQ decouples request acceptance from worker execution.

## Cash pipeline stages

1. **Extract:** parse CSV input and required fields `accountCode`, `adjustmentId`, `currency`, `amount`.
2. **Validate:** classify valid and invalid rows, retaining rejection reasons. Amount must be numeric and zero or positive.
3. **Prepare:** map accepted rows into the configured FRONT CSV format.
4. **Persist:** store accepted staging data, rejected data, original-row/master audit information, load-control state and a pending output-delivery record.
5. **Publish:** write the prepared output to the local filesystem and record output path, SHA-256 and execution reference.

The recovery CLI retries pending local output deliveries using persisted delivery state rather than reloading the input CSV. Load-control protects against reprocessing a source identifier that has already been registered.

## Maven modules

| Module | Responsibility |
| --- | --- |
| `flowforge-core` | Generic pipeline domain model, ordered execution engine, step-executor registry, execution context, step/execution result model and repository abstractions. |
| `flowforge-connectors` | CSV, PostgreSQL, SQL Server and SFTP infrastructure adapters. |
| `flowforge-cash` | Cash pipeline composition, validation, persistence, CLI, output recovery and RabbitMQ worker. |
| `flowforge-application` | Use cases around the engine, pure JDK: execution request contract, request codec port, outbox port and dispatcher, lease-protected request processing. |
| `flowforge-infra-rabbitmq` | RabbitMQ publisher and consumer, retry policy and the JSON implementation of the request codec. |
| `flowforge-api` | Spring Boot MVC endpoints, HTTP Basic security, role authorization, user administration, upload and execution query/submission. |
| `flowforge-architecture-tests` | Test-only module with executable module-boundary rules (ArchUnit). |
| `frontend` | React dashboard, authentication provider, execution views and ADMIN user management. |

The Cash module composes generic pipeline primitives with Cash-specific steps and adapters. The engine has no Cash knowledge:

- **Outcome policy.** Each `PipelineDefinition` carries an `OutcomePolicy` (`com.flowforge.etl.core.outcome`). The engine handles technical failures, when a step throws, by itself. The policy decides the business outcome: when a run is a partial success, when it must stop early although every step succeeded, and which record counts to report. The default policy, `allStepsMustSucceed()`, reports no counts.
- **Cash rules.** `CashOutcomePolicy` (flowforge-cash) holds the Cash rules that used to live in `PipelineExecutor`:
  - When validation fails, `persist-cash` still runs so the rejected rows are kept. The run then fails, attributed to `validate-cash`, and publication is skipped.
  - Accepted and rejected rows together make a `PARTIAL_SUCCESS`.
  - Only rejected rows make a `FAILED` run.
- **Cash results.** Queries for retained Cash rows are a Cash port (`CashResultsRepository`, with a PostgreSQL adapter), not part of the engine's `PipelineExecutionRepository`.

### Enforced boundaries

`flowforge-architecture-tests` turns the module boundaries into tests that run in every build:

- `flowforge-core` depends only on the JDK and never on JDBC. Maven Enforcer additionally bans Spring, database drivers, RabbitMQ, Jackson, Flyway and SSHD from its dependency tree.
- Only `flowforge-api` uses Spring and only it depends on `com.flowforge.etl.api`.
- `flowforge-application` depends only on the JDK and `flowforge-core` (ArchUnit plus Maven Enforcer).
- The RabbitMQ adapter does not depend on connectors, Cash or the API. Connectors do not depend on Cash, the API or the broker: the database outbox and RabbitMQ share the wire format through the application's `PipelineExecutionRequestCodec` port.
- The SQL Server driver is only used by SQL Server adapters.

Rules that the code does not satisfy yet are *frozen* with ArchUnit's `FreezingArchRule`: today's violations are recorded in `flowforge-architecture-tests/src/test/resources/archunit_store`, so only new violations fail. When a violation is fixed, ArchUnit removes it from the store; commit that change. The only frozen rule left covers SQL Server classes outside `sqlserver` packages. `CoreBusinessVocabularyTest` covers what ArchUnit cannot see: it fails if any engine source contains a Cash string literal, such as a context key or a step id.

## Persistence model

The PostgreSQL schema is managed by Flyway (`flowforge-connectors/src/main/resources/db/migration/postgresql`). `V1__baseline.sql` contains the execution audit, step audit, request payload, outbox and execution lease tables; the Cash staging, rejected, master/audit, load-control and output-delivery tables; the source registry; simulated FRONT receipts; and the application user table. The API runs pending migrations on startup. See [PostgreSQL setup](postgresql/README.md).

The lease table is intentionally independent from the execution audit row: a worker can acquire a lease before creating the RUNNING execution snapshot. The lease fencing token is monotonic and retained across release/reacquisition.

SQL Server DDL is retained under `docs/cash/sql` and `docs/sql` for the alternative Cash adapter. Do not assume the PostgreSQL and SQL Server scripts are interchangeable or that they migrate data between providers.

## Messaging and reliability

- API request acceptance uses a transactional outbox so request state and the pending message are persisted together.
- The dispatcher claims a batch of pending messages and publishes them to RabbitMQ using publisher confirms. On PostgreSQL the claim is atomic (`FOR UPDATE SKIP LOCKED` plus a claim expiry, migration `V2__outbox_claim.sql`), so several dispatchers never publish the same message in parallel. A failed publish releases the claim, and a dispatcher that dies leaves claims that expire after one minute. The SQL Server adapter keeps the previous unclaimed read.
- The worker uses a durable queue, configurable prefetch, execution leases and lease renewal.
- Retry handling is bounded by configured retry count and fixed delay; failed requests can be routed to a dead-letter queue.
- Interrupted executions: when a worker acquires the lease of an execution that is still `RUNNING`, the previous worker stopped and its lease expired. The execution is closed as `FAILED` with a reason naming the interrupted step and the steps that completed, and the interrupted step is marked `FAILED` with classification `REQUIRES_HUMAN_INTERVENTION`. The message is then acknowledged instead of going to the dead-letter queue. It is not resumed, because the interrupted step may have written partial data; an operator reconciles before submitting a new execution. A late write from the old worker cannot reopen the row, since updates only apply to `RUNNING` rows.
- Output delivery metadata supports retrying pending local filesystem publication without re-running extraction and validation.

Current reliability boundaries: a crash after the broker confirms but before the outbox row is marked published still republishes the message (at-least-once delivery; the worker's execution claim deduplicates it); dead-letter inspection/replay and complete terminal consumer outcome tracking need operational tooling. These are known gaps, not completed production features.

## Security architecture

- Spring Security protects API routes using stateless HTTP Basic authentication.
- Password hashes use BCrypt (work factor 12).
- Roles: `ADMIN` and `VIEWER`.
- ADMIN can read, upload, submit and manage users.
- VIEWER is read-only for execution and Cash query endpoints.
- User records are stored in PostgreSQL. The initial ADMIN is created from environment variables only if no ADMIN exists.
- The API binds to loopback by default; CORS allows local Vite development origins.

This is a local-development baseline. HTTP Basic must not be exposed over plain HTTP to untrusted networks. Production requires HTTPS, secrets management, rate limiting, stronger identity/session design and operational hardening.

## Technology

- Java 21, Maven, Spring Boot 4.2.0, Spring MVC and Spring Security.
- PostgreSQL 17 as the default local development database; SQL Server adapter retained for Cash.
- RabbitMQ for asynchronous requests.
- Apache Commons CSV for CSV parsing.
- React 18, TypeScript 5 and Vite for the dashboard.
- JUnit 5 and Mockito for automated tests.

## Architecture decisions and known boundaries

- HTTP request acceptance and ETL execution are separate processes.
- PostgreSQL is the current default provider; SQL Server support remains an alternative adapter.
- Cash output delivery is local-filesystem based. A reusable SFTP connector exists, but Cash does not currently publish through SFTP.
- API upload and worker processing rely on a shared filesystem path.
- The current application is a first Cash MVP, not a multi-tenant or production-ready ETL platform.
