
# SmartRail Project Status

## Completed
- Authentication and authorization
- JWT security integration
- Payment integration
- Payment and booking integration tests
- Concurrent payment initiation protected by a pessimistic booking lock
- Reservation expiry functionality
- Train service uses shared resource conflict/not-found exceptions; controller errors flow through the global handler
- Shared not-found, conflict, and business-rule exceptions are applied across auth, booking, payment, and train services; request validation remains HTTP 400

## In Progress
- Cancellation and refund processing (mock refund polling added; real-provider callbacks, durable recovery, and retry policy remain incomplete)

## Planned: Phase 5 Integrations

### Apache Kafka — Planned, not implemented
- First use case: publish `BookingConfirmed` after successful payment confirms the booking; a consumer initially logs the event or calls a placeholder notification service.
- Proposed event fields: event ID, booking ID, optional user ID for notification routing, and event timestamp. Do not publish payment credentials or JPA entities.
- Proposed transaction boundary: raise an application event from `paymentServiceImpl.initiatePayment`; send to Kafka from a `@TransactionalEventListener(AFTER_COMMIT)` so a rolled-back transaction does not publish a confirmation.
- Delivery caveat: after-commit publishing can still lose an event if the application stops or Kafka is unavailable after the database commit. Use bounded retry for the first learning implementation; adopt a transactional outbox if durable delivery is required.
- Consumer requirements: consumer group, event-ID idempotency, bounded retry, and a documented dead-letter or terminal-failure policy.
- Minimum tests: publish after committed confirmation, do not publish on rollback, consumer serialization/processing, retry behavior, and duplicate event handling.
- Current evidence: no Kafka dependency, broker configuration, producer, consumer, topic, event class, outbox, or Kafka test exists in the inspected working tree.

Redis caching, full-stack Docker environment, AWS practice, and GitHub Actions CI/CD remain future milestones outside this Kafka assessment.

## Immediate Next Priority

Continue the business rules and data integrity review from the completion roadmap (SR-047–060).

### Tasks
1. Review booking date, route segment, fare, and passenger validation.
2. Review reservation state transitions and database constraints.
3. Add focused tests for identified gaps.
4. Run relevant tests and record actual results.

## Following Priorities

1. Complete the booking rules and data-integrity review listed above.
2. Verify mock refund reconciliation and define failed-refund retry policy.
3. Verify cancellation/refund behavior with tests and plan durable provider recovery.
4. Start Phase 5 Kafka implementation using the plan in `docs/ARCHITECTURE.md`.
5. Redis, full-stack Docker, AWS deployment practice, CI/CD, monitoring, and performance work remain later milestones.

## Development Standards

- Maintain existing Java and Spring Boot architecture.
- Use PostgreSQL as the database.
- Prefer integration tests for critical booking workflows.
- Avoid breaking completed payment and authentication functionality.
- Update this document whenever feature status changes.

## Important

Before starting any task, inspect the actual codebase.
This document represents project planning, not proof that
a feature is implemented correctly.

## Verification Notes

- Booking request validation is active at `POST /api/v1/bookings`; required IDs, travel date, nonempty seat list, and non-null seat IDs are validated before the service runs. Same source and destination continues to be rejected by the service as HTTP 400.
- `BookingRequestValidationTest` verified missing source/destination/date, same stations, past date, empty seat list, null seat ID, and a valid request against PostgreSQL Testcontainers. Result: 8 tests, 0 failures, 0 errors.
- `SeatReservationConcurrencyTest` verified a repeated reservation for the same booking seat is rejected after the earlier hold is expired, and that only one of two competing bookings can reserve the same seat segment. Result: 2 tests, 0 failures, 0 errors (2026-12-06).
- `UnauthorizedTest` now contains MockMvc/Testcontainers scenarios for unauthenticated access, invalid JWTs, admin-only writes, user profile ownership, booking/payment ownership, and reservation ownership. These tests have not been executed; authorization behavior is not verified by this addition alone.
- Refund changes are implemented in source for the in-process mock: cancellation requires a matching successful payment, refund rows reference the original charge, same-key requests return the existing attempt, and a scheduled poller applies pending refund outcomes. Refund tests and the application build have not been run; real-provider callback and restart recovery remain incomplete.
- 2026-12-06 verification update: removed the erroneous self-profile update rejection and narrowed admin-only user writes to user creation; `UnauthorizedTest` passed (54 tests, 0 failures, 0 errors) using PostgreSQL Testcontainers. Station creation is verified to persist and return HTTP 201 Created.
