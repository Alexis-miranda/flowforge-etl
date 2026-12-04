# Roadmap and release boundaries

FlowForge ETL is an active development project. The first functional milestone is a **Cash MVP / vertical slice**: CSV ingestion, validation, accepted/rejected persistence, output generation, asynchronous dispatch, execution tracking, a local dashboard and initial role-based access control.

This is not a production-certified release. The roadmap below distinguishes delivered capabilities from remaining hardening and product work.

## Delivered in the current Cash MVP

- [x] Modular Java 21 / Maven pipeline engine and Cash workflow.
- [x] CSV extraction and row validation with accepted/rejected classification.
- [x] Cash persistence, load-control/duplicate-load tracking and execution/step audit.
- [x] FRONT CSV output generation and local-filesystem delivery metadata.
- [x] Output-delivery recovery path.
- [x] PostgreSQL default development persistence and SQL Server alternative Cash adapter.
- [x] PostgreSQL request outbox and RabbitMQ asynchronous worker flow.
- [x] Execution leases, bounded fixed-delay retry and dead-letter queue routing.
- [x] Spring Boot REST API and dashboard integration for local CSV upload and execution queries.
- [x] Spring Security HTTP Basic, BCrypt user storage and ADMIN/VIEWER authorization.
- [x] ADMIN user-management API and dashboard screen.
- [x] Local test scenarios for mixed, valid, invalid, header-only and malformed-header CSV inputs.
- [x] Maven backend verification completed locally on the active development branch; see [testing evidence](testing.md).

## Delivered by the architecture refactor (F0–F7)

- [x] Module boundaries enforced by ArchUnit and Maven Enforcer; no frozen rules; Cash-free engine.
- [x] Application layer (pure JDK) with use cases for processing, dispatch, queries and submission.
- [x] PostgreSQL adapters in their own module; SQL Server isolated behind the `-Psqlserver` profile.
- [x] Spring Boot worker with outbox dispatcher, atomic outbox claiming (`SKIP LOCKED`) and graceful shutdown; the API no longer talks to RabbitMQ.
- [x] Interrupted executions are closed as `FAILED` with an explanatory reason instead of looping.
- [x] API by use cases: paged history, statistics, pipeline catalogue, system info, Problem Details, role and password changes; authorization matrix tested.
- [x] Dashboard with a URL per view, typed API client, results and errors page, history filters, and Vitest tests.
- [x] Full UI → outbox → RabbitMQ → worker → PostgreSQL → dashboard run recorded with output hash; see [testing evidence](testing.md).

## Next: reliability and validation

- [ ] Minimal resumption of interrupted executions: needs per-step idempotent Cash loading (today an interrupted run is closed `FAILED` and needs manual reconciliation).
- [ ] Exercise worker crash, retry exhaustion, lease expiry and dead-letter routing against real RabbitMQ.
- [ ] Dead-letter inspection and controlled replay tooling.
- [ ] Record a terminal outcome when a request is dead-lettered before its execution starts (today it can stay `DISPATCHED`).

## Before any public or shared deployment

- [ ] Replace path-based upload handoff with shared/object storage and define file lifecycle/retention.
- [ ] Enforce HTTPS and review authentication/session strategy; consider a dedicated identity provider.
- [ ] Add rate limiting, request throttling, upload quotas, security headers and deployment-grade secret management.
- [ ] Prohibit or safely handle direct API self-disable for the currently authenticated administrator.
- [ ] Add health/readiness endpoints, structured logs, metrics, tracing, alerting and operational runbooks.
- [ ] Add backup/restore procedures and test recovery.
- [ ] Validate lease fencing at every external side-effect boundary and test worker crash/restart scenarios.
- [ ] Define deployment topology, resource limits, network policies and database least-privilege permissions.
- [ ] Add deployed end-to-end tests and security testing with synthetic data.

## Future product capabilities

- [ ] Integrate SFTP publication into Cash workflow if required; the connector exists but is not wired into Cash delivery.
- [ ] Add further business pipelines beyond Cash.
- [ ] Consider scheduling, multi-tenant administration and additional integrations only after product requirements are defined.

## Explicitly out of scope today

Kafka, multi-tenant administration, scheduling UI, production deployment automation and a general-purpose pipeline designer are not delivered capabilities.

Do not use FlowForge with real or sensitive business data until security, storage, retention, operational recovery and deployment requirements have been reviewed.
