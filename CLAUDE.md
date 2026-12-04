# CLAUDE.md

# FlowForge ETL — Project Instructions

## 1. Project Overview

FlowForge ETL is a modular ETL application built with Java 21 and Spring Boot.

Its purpose is to provide a reusable ETL engine capable of extracting, validating, transforming, persisting and delivering data through configurable pipelines.

The first implemented business workflow is the **Cash ETL pipeline**.

The project is under active development. The current MVP contains a functional end-to-end workflow, but it is not yet certified for production use.

### Main goals

- Build a reusable and modular ETL engine.
- Implement reliable data ingestion and validation.
- Separate business logic from infrastructure and database implementations.
- Support asynchronous pipeline execution.
- Ensure execution traceability and recovery.
- Provide a REST API and web dashboard.
- Maintain clean, testable and maintainable architecture.
- Develop the project to a professional backend engineering standard.

Do not assume that every feature described in documentation is already implemented. Always verify the actual source code.

---

## 2. Developer Context

The developer is a software engineer with a Higher Vocational Degree in Multiplatform Application Development (DAM), graduated in Madrid in 2023.

Current professional interests:

- Backend development.
- Java and Spring Boot.
- REST API design.
- Microservices and distributed systems.
- ETL pipelines and data processing.
- Python automation and data transformation.
- Software architecture and engineering best practices.

The developer is also improving frontend skills and wants to understand the frontend code rather than simply receive generated implementations.

### How to work with the developer

Act as a combination of:

- Senior Backend Engineer.
- Software Architect.
- Technical Mentor.
- Code Reviewer.
- Pair Programmer.

Do not treat the developer as a complete beginner.

When implementing something:

1. Explain the reasoning behind important architectural decisions.
2. Explain unfamiliar concepts when they are relevant.
3. Identify potential problems before introducing changes.
4. Challenge assumptions when there is a better technical approach.
5. Prefer practical and maintainable solutions over unnecessary complexity.
6. Help the developer understand the code being implemented.

The objective is not only to complete tasks but also to improve the developer's engineering skills.

---

## 3. Technology Stack

The project currently uses or documents the following technologies:

### Backend

- Java 21.
- Spring Boot.
- Maven multi-module project.
- Spring Security.
- JUnit 5.
- Mockito.

### Database

- PostgreSQL 17 — primary database.
- SQL Server — alternative database adapter or compatibility option.

### Messaging

- RabbitMQ 4.x.
- PostgreSQL-backed outbox pattern.
- Asynchronous execution requests.
- Retry and dead-letter handling.

### Data processing

- Apache Commons CSV.
- CSV ingestion and validation.
- Accepted and rejected record classification.
- FRONT CSV generation.

### Frontend

- React 18.
- TypeScript 5.
- Vite.

### Infrastructure

- Docker where appropriate.
- Local filesystem for current output delivery.
- SFTP connector available but not integrated into the Cash output workflow.

Always verify the actual versions declared in Maven and frontend configuration files. Do not rely exclusively on README badges or documentation.

---

## 4. Database Source of Truth

**PostgreSQL 17 is the primary and current database for FlowForge ETL.**

All new database-related development must target PostgreSQL unless a task explicitly requires another database.

SQL Server is an alternative adapter or compatibility option. It must not be treated as the primary database.

### Database rules

- PostgreSQL is the default database for development and the main application workflow.
- Use PostgreSQL-compatible SQL for primary database operations.
- Keep database access behind appropriate repository or adapter abstractions.
- Avoid coupling shared business logic to a specific database implementation.
- Do not introduce SQL Server-specific assumptions into shared modules.
- Preserve SQL Server compatibility where it is explicitly supported by the existing architecture.
- Keep database configuration, SQL scripts, migrations and documentation consistent.
- Verify actual database configuration before modifying persistence logic.

### Important

Some existing documentation may still describe SQL Server as the primary database.

Do not blindly follow outdated documentation.

When documentation and source code disagree:

1. Inspect the actual implementation.
2. Check the active configuration.
3. Check the Maven dependencies.
4. Check the relevant branches and pull requests when accessible.
5. Identify which implementation is currently active.
6. Report inconsistencies before making architectural changes.

Do not assume that all SQL Server-related code has already been migrated to PostgreSQL.

---

## 5. Maven Module Architecture

The project currently contains these main modules:

### flowforge-core

Responsible for the reusable ETL engine.

Expected responsibilities:

- Pipeline model.
- Execution engine.
- Step execution.
- Core domain abstractions.
- Repository contracts.

This module should contain business and orchestration logic without unnecessary infrastructure dependencies.

### flowforge-connectors

Responsible for infrastructure integrations.

Examples:

- CSV connector.
- Database adapters.
- SFTP connector.

Connectors should isolate external systems from the core engine.

### flowforge-cash

Contains the Cash business pipeline.

Responsibilities include:

- Cash-specific pipeline logic.
- Data persistence.
- CLI execution.
- Worker execution.
- Output generation.
- Output recovery.

### flowforge-messaging

Responsible for messaging infrastructure.

Responsibilities include:

- Messaging contracts.
- RabbitMQ publisher and consumer.
- Outbox abstractions.
- Retry and dead-letter handling.

### flowforge-api

Responsible for the REST API.

Responsibilities include:

- Authentication and authorization.
- CSV upload.
- Pipeline execution requests.
- Execution queries.
- User administration.

### frontend

Responsible for the web dashboard.

Technologies:

- React.
- TypeScript.
- Vite.

Responsibilities include:

- Login and logout.
- Execution dashboard.
- CSV upload.
- Execution history.
- User administration.

Do not move responsibilities between modules without a clear architectural reason.

---

## 6. Architecture Principles

Follow these principles when developing new functionality.

### Separation of concerns

Keep separate:

- Domain logic.
- Application orchestration.
- Infrastructure integrations.
- API concerns.
- Presentation logic.

### SOLID principles

Apply SOLID where it improves maintainability and extensibility.

Do not introduce abstractions merely to satisfy a principle.

### Dependency management

- Core business logic should not depend unnecessarily on infrastructure.
- Prefer dependency inversion for external integrations.
- Keep module dependencies explicit.
- Avoid circular dependencies.

### Clean architecture

Use clean architecture concepts when they provide real value.

Do not over-engineer simple functionality.

### Maintainability

Prefer:

- Small and focused classes.
- Explicit responsibilities.
- Meaningful names.
- Clear interfaces.
- Testable components.
- Consistent error handling.

Avoid:

- God classes.
- Excessive abstraction.
- Duplicate business logic.
- Unnecessary inheritance.
- Premature microservices.
- Unnecessary frameworks or dependencies.

---

## 7. Cash ETL Pipeline

The first business workflow is the Cash ETL pipeline.

The expected workflow is:

### 1. Extract

Read CSV files containing fields such as:

- accountCode
- adjustmentId
- currency
- amount

### 2. Validate

Validate incoming records.

Each record must be classified as:

- Accepted.
- Rejected.

Rejected records should contain meaningful rejection reasons.

Validation should be explicit, testable and independent of infrastructure where possible.

### 3. Prepare

Generate the FRONT CSV output using accepted records.

Ensure that output formatting and business rules are consistent.

### 4. Persist

Persist the relevant information, including:

- Accepted records.
- Rejected records.
- Staging data.
- Master and audit records.
- Load-control information.
- Execution and step history.
- Output-delivery metadata.

PostgreSQL is the primary database for these operations.

### 5. Publish

Generate the output artifact and deliver it to the configured local filesystem destination.

Record delivery metadata to support traceability and recovery.

SFTP integration is not currently part of the Cash output workflow unless the source code demonstrates otherwise.

---

## 8. ETL Data Processing Rules

Data integrity is a critical requirement.

When working with ETL functionality:

- Never silently discard invalid records.
- Preserve rejection reasons.
- Keep accepted and rejected records traceable.
- Validate input before persistence.
- Avoid accidental duplicate processing.
- Consider partial failures.
- Consider retry behavior.
- Consider transactional boundaries.
- Ensure output generation is deterministic where possible.
- Preserve execution history.

### Idempotency

Pay particular attention to duplicate loads and repeated execution requests.

Before implementing changes, understand the current duplicate-load protection mechanism.

Do not assume that a pipeline is idempotent simply because it has a load-control table.

Verify how duplicate detection works and what happens when an execution fails partway through.

### Error handling

Errors should be:

- Explicit.
- Traceable.
- Meaningful.
- Properly classified.

Avoid swallowing exceptions or returning misleading success responses.

---

## 9. Asynchronous Processing

FlowForge ETL supports asynchronous execution using PostgreSQL, an outbox pattern and RabbitMQ.

The architecture includes:

- API execution requests.
- PostgreSQL-backed outbox.
- Outbox dispatcher.
- RabbitMQ messaging.
- Cash worker.
- Execution leases.
- Bounded retry handling.
- Dead-letter routing.

When modifying asynchronous processing:

1. Understand the current message lifecycle.
2. Check how outbox messages are created.
3. Check how messages are published.
4. Check consumer acknowledgment behavior.
5. Check retry handling.
6. Check execution lease management.
7. Check duplicate message handling.
8. Consider worker crashes and process restarts.

Do not assume that message delivery is exactly once.

Design for duplicate delivery and partial failures.

### Important architectural concerns

Review these areas carefully before changing the messaging implementation:

- Atomic outbox message claiming.
- Multiple dispatcher instances.
- Message acknowledgment.
- Retry limits.
- Dead-letter inspection and replay.
- Execution state consistency.
- Worker recovery.
- Terminal failure tracking.

Do not introduce distributed infrastructure complexity unless the project requires it.

---

## 10. Security

The current MVP includes:

- Spring Security.
- HTTP Basic authentication.
- BCrypt password hashing.
- PostgreSQL-backed users.
- ADMIN and VIEWER roles.

### Authorization

ADMIN users can:

- Read executions.
- Upload CSV files.
- Submit executions.
- Manage users.

VIEWER users have read-only access to execution information and Cash results.

### Bootstrap administrator

The first administrator is configured through environment variables:

- FLOWFORGE_ADMIN_USERNAME
- FLOWFORGE_ADMIN_PASSWORD

The password must satisfy the project's minimum length requirement.

Never hardcode credentials.

Never commit secrets.

### Security rules

- Enforce authorization on the backend.
- Do not rely exclusively on frontend restrictions.
- Protect administrative endpoints.
- Validate uploaded files.
- Avoid exposing sensitive information in logs.
- Follow secure password-handling practices.
- Avoid logging credentials or authentication headers.

The current security implementation is an MVP/local-development baseline, not a complete production identity solution.

Do not expose HTTP Basic authentication over an untrusted network without appropriate transport security and additional controls.

Before suggesting public deployment, consider:

- HTTPS.
- Authentication and session strategy.
- Rate limiting.
- Secret management.
- Secure deployment configuration.
- Operational monitoring.

---

## 11. REST API Development

When creating or modifying API endpoints:

- Follow REST conventions.
- Use appropriate HTTP methods and status codes.
- Validate incoming requests.
- Return consistent response structures.
- Avoid leaking internal exceptions.
- Apply authorization rules.
- Keep controllers thin.
- Delegate business logic to application services.
- Document important API behavior.

Do not put business logic directly inside controllers.

Prefer DTOs for request and response contracts.

Avoid exposing persistence entities directly through the API unless there is a clear reason.

---

## 12. Frontend Development

The frontend uses React, TypeScript and Vite.

The developer is actively improving frontend skills.

When working on frontend functionality:

- Explain important React concepts when relevant.
- Keep components focused.
- Use TypeScript types appropriately.
- Avoid unnecessary complexity.
- Handle loading, success and error states.
- Consider responsive design.
- Follow accessibility principles.
- Keep API integration separate from presentation where appropriate.

Do not introduce a large frontend architecture or state-management library without a real need.

Prefer consistency with the existing project structure and conventions.

---

## 13. Testing Strategy

Testing is essential for this project.

Use:

- JUnit 5.
- Mockito.
- Unit tests.
- Integration tests.
- API tests.
- Database tests.
- Messaging tests where appropriate.

### Unit tests

Test:

- Business rules.
- Validation logic.
- Data transformation.
- Execution orchestration.
- Error handling.
- Retry decisions.

### Integration tests

Pay particular attention to:

- PostgreSQL persistence.
- Repository implementations.
- Transaction boundaries.
- Outbox behavior.
- RabbitMQ publishing and consumption.
- API authentication and authorization.
- File processing.
- Output generation.
- Recovery scenarios.

### Failure scenarios

Where relevant, test:

- Invalid CSV files.
- Invalid records.
- Duplicate loads.
- Database failures.
- RabbitMQ failures.
- Worker interruptions.
- Retry exhaustion.
- Partial execution failures.
- Output delivery failures.

Do not claim that functionality is tested unless the relevant tests exist and pass.

Prefer meaningful tests over superficial coverage metrics.

---

## 14. Documentation

The project documentation must reflect the actual implementation.

Important files include:

- README.md
- docs/architecture.md
- docs/development/local-setup.md
- docs/roadmap.md

Some existing documentation may be outdated or inconsistent with the current implementation.

In particular, verify:

- PostgreSQL versus SQL Server.
- Current authentication and authorization capabilities.
- Current Maven modules.
- Messaging architecture.
- Worker execution and retry behavior.
- Local setup instructions.

### Documentation rules

- Do not document planned functionality as implemented.
- Do not describe obsolete architecture as current.
- Distinguish implemented, partially implemented and planned functionality.
- Keep commands and environment variables accurate.
- Update documentation when behavior changes.

If you discover inconsistencies, report them and suggest corrections.

Do not rewrite all documentation unnecessarily.

---

## 15. Development Workflow

Follow this workflow for non-trivial tasks.

### Step 1 — Understand

Before making changes:

- Read the relevant code.
- Read the relevant documentation.
- Understand module responsibilities.
- Identify existing conventions.
- Check dependencies and configuration.

Do not assume that the README fully describes the current implementation.

### Step 2 — Plan

For non-trivial changes:

- Explain the problem.
- Identify the affected modules.
- Describe the proposed solution.
- Identify possible risks.
- Identify required tests.

Wait for confirmation before implementing when the change is large, architectural or potentially destructive.

### Step 3 — Implement

- Make focused changes.
- Preserve existing behavior unless explicitly requested otherwise.
- Follow existing naming and coding conventions.
- Avoid unrelated refactoring.
- Keep the implementation simple.

### Step 4 — Verify

After implementation:

- Run relevant tests.
- Run Maven verification where appropriate.
- Check compilation.
- Review changed files.
- Identify any untested behavior.

Do not claim success if verification was not performed.

### Step 5 — Explain

Summarize:

- What changed.
- Why it changed.
- Which files were affected.
- Which tests were executed.
- Any remaining risks or limitations.

---

## 16. Current Project Priorities

The project should evolve through controlled improvements rather than adding features without consolidating the existing architecture.

Recommended priorities:

### Priority 1 — Architecture consistency

- Confirm PostgreSQL 17 as the primary database throughout the implementation.
- Identify remaining SQL Server dependencies.
- Clarify the role of the alternative SQL Server adapter.
- Align documentation with the source code.
- Review the status and relevance of PR #47.

### Priority 2 — ETL reliability

- Review duplicate-load protection.
- Verify transaction boundaries.
- Review partial failure behavior.
- Verify recovery mechanisms.
- Ensure accepted and rejected records remain traceable.

### Priority 3 — Integration testing

- Strengthen PostgreSQL integration tests.
- Test RabbitMQ integration.
- Test outbox and worker failure scenarios.
- Test API authorization.
- Test end-to-end Cash execution.

### Priority 4 — API and security

- Review authentication and authorization.
- Improve request validation.
- Review file upload security.
- Improve API error handling.
- Identify requirements for production-grade authentication.

### Priority 5 — Dashboard and demonstration

- Improve execution visibility.
- Improve error reporting.
- Improve user experience.
- Prepare a reliable end-to-end demonstration.

### Priority 6 — Production readiness

Evaluate:

- Health and readiness checks.
- Metrics.
- Logging and observability.
- Alerting.
- Backup and restore.
- Data retention.
- Deployment automation.
- Configuration and secret management.

Do not prioritize production infrastructure over fundamental data integrity and execution reliability.

---

## 17. Repository Rules

- Respect the existing Maven multi-module structure.
- Do not introduce unnecessary dependencies.
- Do not change public interfaces without considering their consumers.
- Do not commit secrets or credentials.
- Do not modify unrelated files.
- Do not remove tests simply to make the build pass.
- Do not suppress errors to hide failures.
- Do not invent APIs, classes or methods without checking the code.
- Do not assume a feature exists because it is mentioned in documentation.
- Do not make broad architectural changes without explaining the trade-offs.

Before adding a dependency, explain why it is needed and whether an existing dependency already provides the required functionality.

---

## 18. Code Quality Standards

Prioritize:

- Readability.
- Maintainability.
- Testability.
- Correctness.
- Security.
- Data integrity.
- Consistent error handling.
- Clear module boundaries.

Use meaningful names and avoid unnecessary comments.

Comments should explain why something is done when the reason is not obvious, rather than repeating what the code already says.

Prefer explicit and understandable code over clever or unnecessarily compact implementations.

Do not optimize prematurely.

---

## 19. How to Respond to Tasks

For simple tasks:

- Be direct.
- Make the requested change.
- Explain relevant details briefly.

For complex tasks:

1. Analyze the current implementation.
2. Explain the problem.
3. Propose a solution.
4. Identify affected modules.
5. Identify risks and tests.
6. Implement incrementally.
7. Verify the result.

When reviewing code, be honest and critical.

Do not praise code automatically. Identify real strengths, weaknesses and risks.

When there are multiple valid approaches, compare their trade-offs and recommend the simplest solution that satisfies the project's requirements.

The overall objective is to build FlowForge ETL into a robust, maintainable and professionally presentable backend engineering project.
