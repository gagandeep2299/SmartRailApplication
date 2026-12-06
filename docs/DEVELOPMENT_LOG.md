
# SmartRail - Development Log

This document records the actual development progress,
technical decisions, bugs and testing activities.

---

## 1. Project Development Timeline

### Phase 1 - Foundation

Status: Completed / Verify

Work:
- Initial Spring Boot project setup.
- Database configuration.
- Entity development.
- Repository implementation.
- DTO implementation.
- REST API development.

### Phase 2 - Train Management

Status: Completed / Verify

Work:
- Station management.
- Train management.
- Route management.
- Route stop implementation.
- Coach management.
- Seat management.
- Fare management.

### Phase 3 - Authentication and Authorization

Status: Completed

Work:
- Spring Security integration.
- JWT authentication.
- Authorization implementation.

Verification:
- Record actual security tests and results.

### Phase 4 - Booking Management

Status: In Progress

Work:
- Booking creation.
- Seat allocation.
- Seat locking.
- Reservation expiry.
- Booking status management.

Current status:
- Seat locking: Implemented for booking reservation flow; pessimistic booking and seat locks are acquired in the same transaction.
- Reservation expiry: Implemented.
- Concurrent booking protection: Verified for competing requests for the same seat segment.

### Phase 5 - Payment Integration

Status: Integration Completed

Work:
- Payment integration.
- Payment status handling.
- Booking and payment workflow integration.

Verification:
- Record actual payment integration tests.
- Record payment failure and duplicate request coverage.

### Phase 6 - Integration Testing

Status: Completed / Verify

Work:
- Payment integration tests.
- Booking integration tests.

Record:
- Test scenarios.
- Test execution date.
- Test results.
- Failed test cases.
- Fixes applied.

### Phase 7 - Cancellation and Refund

Status: In Progress (mock gateway; not production-ready)

Implemented in source:
- Booking cancellation.
- Cancellation eligibility for confirmed bookings with a matching successful payment.
- Refund attempts linked to the original successful payment.
- Mock refund outcomes and same-key replay of saved refund attempts.
- Seat release during cancellation and automatic refund after a successful charge cannot confirm expired holds.

Remaining:
- Verify scheduled reconciliation of pending mock refunds and define failed-refund retry policy.
- Implement provider callbacks, signature verification, and durable recovery before production use.
- Run refund tests and validate the payment schema migration.

---

## 2. Current Development Status

| Feature | Status |
|---|---|
| Authentication | Completed |
| Authorization | Completed |
| Train management | Verify |
| Route management | Verify |
| Booking | Verify |
| Payment integration | Completed |
| Payment/booking integration tests | Completed |
| Reservation expiry | Completed |
| Seat locking | Implemented for reservation flow |
| Concurrent booking protection | Verified for same-seat segment conflict |
| Cancellation | Implemented in source; verification not run |
| Refund | Mock flow implemented; reconciliation and production recovery incomplete |

Important: Verify statuses against source code and test results.

---

## 3. Current Sprint

### Objective
Complete reliable seat locking and concurrent booking protection.

### Tasks
- Inspect existing seat locking logic.
- Review transaction boundaries.
- Verify database locking strategy.
- Prevent duplicate seat allocation.
- Handle expired reservations.
- Add concurrency integration tests.
- Verify booking/payment consistency.

### Definition of Done
- No duplicate confirmed bookings for the same seat and journey.
- Concurrent booking scenarios are tested.
- Expired reservations release seats correctly.
- Relevant integration tests pass.
- No regression in payment and booking workflows.

---

## 4. Technical Decisions

Record important decisions here.

Format:

### Decision: [Title]

Date:
Context:
Problem:
Options considered:
Chosen approach:
Reason:
Trade-offs:
Implementation files:
Tests:

---

## 5. Bugs and Resolutions

### Bug: Payment ownership lookups and concurrent payment initiation

Date: 2026-11-26

Root cause:
- Success, failure, and expiry payment test fixtures did not set the booking owner, while `findByIdAndUser_Id` and payment lookup require `booking.user.id`.
- Concurrent payment initiation used a non-locking owner lookup, allowing both requests to observe `PENDING_PAYMENT`.

Affected components:
- `BookingServiceImpl` ownership flow and payment initiation.
- `bookingRepository` and payment integration tests.

Fix:
- Added booking ownership to the three affected fixtures.
- Added a pessimistic-write repository lookup scoped by booking ID and user ID.
- Payment initiation now acquires that lock before changing payment or booking state.

Verification:
- Ran the four affected payment integration tests.
- Result: 4 tests, 0 failures, 0 errors; Maven BUILD SUCCESS.
Status:

---

## 6. Testing History

Record actual test execution.

| Date | Test Area | Result | Notes |
|---|---|---|---|
| YYYY-MM-DD | Payment integration | Pending record | Add actual result |
| YYYY-MM-DD | Booking integration | Pending record | Add actual result |
| 2026-12-06 | Seat reservation concurrency | 2 tests, 0 failures, 0 errors | Duplicate reservation after expired hold and competing bookings for the same seat segment; PostgreSQL Testcontainers |

---

## 7. Development Notes

### 2026-12-06 — Pending mock refund polling
- Added a scheduled poller for refund rows in `REFUNDED_PENDING`; it checks the mock gateway outside the status-update transaction.
- Added a locked status updater that applies `REFUNDED` or `FAILED` outcomes idempotently and updates the booking state.
- Added a mock-only endpoint to simulate a pending refund reaching a terminal outcome. Poll frequency is configurable with `REFUND_POLL_DELAY_MS`.
- Production provider callbacks, signature checks, durable event deduplication, and recovery after restart are not implemented.
- Verification: tests/build not run.

### 2026-12-06 — Seat reservation duplicate protection verification
- Added an integration test that retries reservation for the same booking seat after its prior hold is marked expired; the service rejects the retry and persists no second reservation row.
- Updated the fixture with route stations/stops required by reservation route validation.
- Verification: `SeatReservationConcurrencyTest` — 2 tests, 0 failures, 0 errors (PostgreSQL Testcontainers, Java 21 runtime).

### 2026-11-28 — Booking request validation
- Activated Jakarta Bean Validation on `bookingController.createBooking`; existing `bookingRequest` constraints now reject missing IDs/date, past travel dates, empty seat lists, and null seat IDs before service/database work.
- Kept same-source/destination rejection in the existing booking service rule; the global exception handler returns HTTP 400 for this and formats it in the shared API error envelope.
- Added PostgreSQL Testcontainers/MockMvc coverage for the seven invalid request cases and a valid booking flow. Each invalid case asserts no booking, booking-seat, or reservation rows were persisted.
- Verification: `BookingRequestValidationTest` — 8 tests, 0 failures, 0 errors (Java 21 runtime; Maven Surefire completed the test set successfully).

### 2026-11-28 — Authorization integration test scenarios
- Added `UnauthorizedTest` MockMvc/Testcontainers coverage for unauthenticated and invalid-token requests, normal-user access to admin write routes, admin authorization, profile ownership, and cross-user booking/payment/reservation access.
- Added a positive reservation-ownership scenario and isolated test fixtures with cleanup between test methods.
- Added the Spring Boot 4 MVC test starter and updated the `AutoConfigureMockMvc` import to its Boot 4 package.
- Verification: tests/build not run; not requested.

### 2026-12-03 — Refund flow hardening
- Refund rows reference the original successful payment, and repeated refund requests with the same booking/payment/key return the existing attempt.
- Refund keys are namespaced in the mock gateway; another refund is blocked while an earlier attempt is pending.
- Booking cancellation now requires exactly one successful payment matching the booking total. Reservation cancellation locks and updates the reservation row returned by the locking query.
- A successful charge that cannot confirm expired seat holds now records and processes an automatic mock refund instead of throwing and rolling back local state.
- Added a Flyway migration and updated the SQL fixture schema for the payment self-reference.
- Added focused refund service tests for successful, pending, and repeated-key outcomes.
- Verification: tests/build not run in this change.

### 2026-11-19 — Service exception handling migration
- Migrated missing-resource failures to `ResourceNotFoundException`, duplicate resource checks to `ResourceConflictException`, and booking/seat state conflicts to `BusinessRuleViolationException` across auth, booking, payment, and train services.
- Kept malformed or inconsistent request input as `IllegalArgumentException` (HTTP 400); removed the broad exception swallow in station creation so persistence errors reach centralized handling.
- Payment idempotency conflicts now use the shared conflict exception. Database integrity failures remain subject to the global persistence mapping.
- Verification: tests/build not run; not requested.

Record:
- Important discoveries.
- Performance improvements.
- Database changes.
- API changes.
- Architectural improvements.
- Lessons learned.

### 2026-12-06 — Profile update authorization correction
- Removed the service guard that rejected a user's own profile update and removed admin-only matchers that also captured `PUT /api/v1/users`.
- Kept user creation admin-only and updated the station creation test to expect HTTP 201 Created.
- Verification: `UnauthorizedTest` passed, 54 tests with 0 failures and 0 errors (PostgreSQL Testcontainers).

### 2026-11-19 — Train exception handling
- Replaced duplicate train number and missing-train exceptions with `ResourceConflictException` and `ResourceNotFoundException`.
- Removed train controller service-call catches so `GlobalExceptionHandler` formats errors; successful responses are unchanged.
- Invalid train status remains an `IllegalArgumentException` and is handled as HTTP 400.
- Verification: tests/build not run; not requested.

---

## 8. Next Development Priorities

1. Review booking rules and data integrity (roadmap SR-047–060).
2. Complete cancellation/refund reconciliation and production recovery.
3. Expand regression and end-to-end testing.
4. Plan Redis and Kafka work after the core workflow review.
5. Improve observability and deployment readiness.

### 2026-12-06 — Phase 5 Kafka assessment
- Inspected the current booking/payment flow, transaction boundaries, Maven dependencies, application properties, Docker Compose, and existing architecture/status documentation.
- Confirmed Kafka is not currently integrated: no Kafka dependency, broker service/configuration, producer, consumer, topic, event class, or Kafka tests were found.
- Recorded the planned booking-confirmation event flow in `docs/ARCHITECTURE.md` and `docs/PROJECT_STATUS.md`. The proposed first version uses an `AFTER_COMMIT` transaction event listener and calls out the delivery gap versus a transactional outbox.
- Kafka remains Planned. No source, tests, Maven configuration, or Docker configuration were changed; no tests/build were run.
