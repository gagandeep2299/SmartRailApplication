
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
- Seat locking
- Concurrent seat booking protection

## Not Started
- Cancellation workflow
- Refund workflow

## Immediate Next Priority

Complete seat locking and verify concurrent booking behavior.

### Tasks
1. Inspect existing seat locking implementation.
2. Understand current database locking strategy.
3. Prevent simultaneous booking of the same seat.
4. Verify transaction boundaries.
5. Handle reservation expiry and seat release.
6. Add concurrent booking integration tests.
7. Verify payment and booking consistency.

## Following Priorities

1. Cancellation workflow
2. Refund processing
3. Failure recovery and idempotency
4. Kafka-based asynchronous processing, if appropriate
5. Monitoring and logging
6. Performance testing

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
- `UnauthorizedTest` now contains MockMvc/Testcontainers scenarios for unauthenticated access, invalid JWTs, admin-only writes, user profile ownership, booking/payment ownership, and reservation ownership. These tests have not been executed; authorization behavior is not verified by this addition alone.
