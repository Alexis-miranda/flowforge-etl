# FlowForge ETL architecture

## Scope and maturity

FlowForge is a modular ETL application. The first implemented business vertical slice is Cash ETL. The current local-development runtime combines a React dashboard, Spring Boot REST API, PostgreSQL, RabbitMQ and a separately running Cash worker.

PostgreSQL is the database of every process. SQL Server adapters remain in the optional `flowforge-infra-sqlserver` module (built with `-Psqlserver`); no executable wires them.

**Related references:** [runtime architecture diagram](diagrams/flowforge-runtime.mmd) · [testing strategy and evidence](testing.md)

## Runtime components

| Component | Responsibility |
| --- | --- |
| React + TypeScript dashboard | Login, overview, pipelines, executions, results, history, settings, CSV upload, and ADMIN user/source management. |
| Spring Boot API | Authenticates requests, enforces roles, accepts uploads/submissions, records requests in the outbox, exposes execution queries. It does not connect to RabbitMQ. |
| PostgreSQL | User accounts, execution history, step history, request outbox, leases, Cash staging/rejected/master/load-control/output-delivery data. |
| RabbitMQ | Durable request queue, retry queue and dead-letter queue. |
| Worker (Spring Boot, no web server) | Dispatches the outbox to RabbitMQ; consumes queued requests, acquires a lease, runs the Cash pipeline and records results. |
| Local filesystem | Uploaded source CSVs and generated FRONT output artifacts. |

## End-to-end request flow

1. An ADMIN signs in to the dashboard using HTTP Basic credentials.
2. The dashboard uploads a CSV to `POST /api/uploads`; the API stores it and calls the `SubmitExecution` use case.
3. The API validates the request. For uploads, it writes the CSV to `FLOWFORGE_UPLOAD_DIR` and submits the resulting path.
4. The API stores the execution request and an outbox message in PostgreSQL.
5. The worker's outbox dispatcher claims pending messages and publishes them to RabbitMQ.
6. A worker consumes the message, acquires/renews an execution lease and invokes the Cash pipeline.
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
| `flowforge-infra-postgres` | PostgreSQL implementations of the engine and application ports on an injected `DataSource`, the PostgreSQL failure classifier and the Flyway migrations. |
| `flowforge-connectors` | CSV and SFTP connectors. |
| `flowforge-cash` | Cash pipeline composition, validation, FRONT output, delivery and recovery. Its PostgreSQL adapters live in `cash.infrastructure.postgres`. |
| `flowforge-worker` | Spring Boot process without a web server: wires the adapters, runs the RabbitMQ consumer and the outbox dispatcher, and hosts the Cash CLIs. |
| `flowforge-infra-sqlserver` | Optional SQL Server adapters (engine, outbox, lease, Cash), built only with `-Psqlserver`. |
| `flowforge-application` | Use cases around the engine, pure JDK: execution request contract, request codec port, outbox port and dispatcher, lease-protected request processing. |
| `flowforge-infra-rabbitmq` | RabbitMQ publisher and consumer, retry policy and the JSON implementation of the request codec. |
| `flowforge-api` | Thin Spring MVC controllers over application use cases (`SearchExecutions`, `GetExecutionStatistics`, `ListPipelines`, `SubmitExecution`), HTTP Basic security, role authorization, user administration, CSV upload, system info. Writes requests to the outbox only. |
| `flowforge-architecture-tests` | Test-only module with executable module-boundary rules (ArchUnit). |
| `frontend` | React dashboard: React Router views, a typed API client (`src/api`) that holds the credentials, and Vitest tests. |

The Cash module composes generic pipeline primitives with Cash-specific steps and adapters. The engine has no Cash knowledge:

- **Outcome policy.** Each `PipelineDefinition` carries an `OutcomePolicy` (`com.flowforge.etl.core.outcome`). The engine handles technical failures, when a step throws, by itself. The policy decides the business outcome: when a run is a partial success, when it must stop early although every step succeeded, and which record counts to report. The default policy, `allStepsMustSucceed()`, reports no counts.
- **Cash rules.** `CashOutcomePolicy` (flowforge-cash) holds the Cash rules that used to live in `PipelineExecutor`:
  - When validation fails, `persist-cash` still runs so the rejected rows are kept. The run then fails, attributed to `validate-cash`, and publication is skipped.
  - Accepted and rejected rows together make a `PARTIAL_SUCCESS`.
  - Only rejected rows make a `FAILED` run.
- **Cash results.** Queries for retained Cash rows are a Cash port (`CashResultsRepository`, with a PostgreSQL adapter), not part of the engine's `PipelineExecutionRepository`.

### Enforced boundaries

`flowforge-architecture-tests` turns the module boundaries into tests that run in every build. Dependencies point inwards: executables (`flowforge-api`, `flowforge-worker`) → adapters (`flowforge-infra-postgres`, `flowforge-infra-rabbitmq`, `flowforge-connectors`, `cash.infrastructure`) → business (`flowforge-cash`) → `flowforge-application` → `flowforge-core`.

- `flowforge-core` depends only on the JDK and never on JDBC. Maven Enforcer additionally bans Spring, database drivers, RabbitMQ, Jackson, Flyway, SSHD and other FlowForge modules from its dependency tree.
- `flowforge-application` depends only on the JDK and `flowforge-core` (ArchUnit plus Maven Enforcer).
- Cash business code does not depend on its own adapters (`cash.infrastructure`), on PostgreSQL, on RabbitMQ or on JDBC. The executables choose the adapters.
- Spring is used only by the two executables, which do not depend on each other and are not depended on.
- Adapters do not depend on each other or on Cash: the database outbox and RabbitMQ share the wire format through the application's `PipelineExecutionRequestCodec` port.
- Nothing in the default build references SQL Server.

No rule is frozen any more. `CoreBusinessVocabularyTest` covers what ArchUnit cannot see: it fails if any engine source contains a Cash string literal, such as a context key or a step id.

## Persistence model

The PostgreSQL schema is managed by Flyway (`flowforge-infra-postgres/src/main/resources/db/migration/postgresql`). `V1__baseline.sql` contains the execution audit, step audit, request payload, outbox and execution lease tables; the Cash staging, rejected, master/audit, load-control and output-delivery tables; the source registry; simulated FRONT receipts; and the application user table. The API and the worker run pending migrations on startup (Flyway's lock makes concurrent runs safe). See [PostgreSQL setup](postgresql/README.md).

Adapters receive a `javax.sql.DataSource`. In the API and the worker it is Spring Boot's pooled HikariCP data source; the command-line tools and tests use `PostgresDataSources`, built from the `FLOWFORGE_DB_*` variables. The adapters keep their explicit JDBC SQL instead of moving to `JdbcTemplate`: the SQL is already reviewed and tested, and a rewrite would change every statement without changing behaviour.

The lease table is intentionally independent from the execution audit row: a worker can acquire a lease before creating the RUNNING execution snapshot. The lease fencing token is monotonic and retained across release/reacquisition.

SQL Server DDL is retained under `docs/cash/sql` and `docs/sql` for the optional `flowforge-infra-sqlserver` module. Do not assume the PostgreSQL and SQL Server scripts are interchangeable or that they migrate data between providers.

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
- ADMIN can read, upload CSVs (which queues executions), and manage sources and users.
- VIEWER is read-only for executions, statistics, pipelines, system info and Cash results, and can change their own password.
- The full route-by-role matrix is in [api-reference.md](api-reference.md#endpoints) and is tested by `ApiSecurityTest`.
- The dashboard keeps the Basic credentials inside its API client module (not React state, not `localStorage`); a reload signs out. Hidden buttons are a convenience; the API decides.
- User records are stored in PostgreSQL. The initial ADMIN is created from environment variables only if no ADMIN exists.
- The API binds to loopback by default; CORS allows local Vite development origins.

This is a local-development baseline. HTTP Basic must not be exposed over plain HTTP to untrusted networks. Production requires HTTPS, secrets management, rate limiting, stronger identity/session design and operational hardening.

## Technology

- Java 21, Maven, Spring Boot 4.2.0, Spring MVC and Spring Security.
- PostgreSQL 17 as the default local development database; SQL Server adapter retained for Cash.
- RabbitMQ for asynchronous requests.
- Apache Commons CSV for CSV parsing.
- React 18, TypeScript 5 and Vite for the dashboard.
- JUnit 5, Mockito, ArchUnit and Testcontainers for backend tests; Vitest and Testing Library for the dashboard.
- React Router for dashboard navigation.

## API layer

Each controller translates HTTP to one use case and back. Queries that list or aggregate executions (`ExecutionQueryRepository`) are answered by a single SQL query in `PostgresExecutionQueryRepository`, which merges the outbox (requests not started yet: `QUEUED`/`DISPATCHED`) with the execution table, so history pages and statistics do not issue one query per row. Pipelines are described by `PipelineDescriptor` beans (the Cash one lives in `flowforge-cash`); `SubmitExecution` rejects an unknown pipeline type or a missing required parameter before anything is queued. Errors are returned as Problem Details by `ApiExceptionHandler`, which never exposes exception messages of unexpected failures.

User accounts stay in the API module with `JdbcTemplate`: they exist only to authenticate API callers and have no use outside it.

The API code is organised by feature under `com.flowforge.etl.api`, with only the Spring Boot application class at the root:

| Package | Contents |
| --- | --- |
| `config` | `ApiPersistenceConfiguration`: wires the PostgreSQL adapters and use cases as beans. |
| `error` | `ApiExceptionHandler`: Problem Details responses. |
| `security` | Security filter chain, user-details lookup for HTTP Basic, `/api/auth` endpoint. |
| `user` | User administration endpoint and service, bootstrap ADMIN and demo accounts. |
| `execution` | Execution and pipeline catalogue endpoints, execution queries. |
| `upload` | CSV upload endpoint and service, duplicate-content lookup. |
| `source` | Back Office source registry endpoint and service. |
| `front` | Simulated FRONT receiver endpoint and service. |
| `system` | System information endpoint and service. |

Each package holds its controller next to the service it calls, so a feature can be read in one place. Tests mirror the same packages.

## Architecture decisions and known boundaries

- HTTP request acceptance and ETL execution are separate processes.
- PostgreSQL is the current default provider; SQL Server support remains an alternative adapter.
- Cash output delivery is local-filesystem based. A reusable SFTP connector exists, but Cash does not currently publish through SFTP.
- API upload and worker processing rely on a shared filesystem path.
- The current application is a first Cash MVP, not a multi-tenant or production-ready ETL platform.
