
# SmartRail - System Architecture

## 1. Project Overview

SmartRail is a railway ticket booking backend application
built using Java, Spring Boot, Spring Data JPA and PostgreSQL.

### Primary Objectives
- Search trains and routes.
- View train schedules and seat availability.
- Book railway tickets.
- Process payments.
- Manage reservations.
- Cancel bookings and process refunds.
- Prevent duplicate and concurrent seat bookings.

## 2. Technology Stack

| Component | Technology |
|---|---|
| Language | Java |
| Framework | Spring Boot |
| ORM | Hibernate / JPA |
| Database | PostgreSQL |
| Security | Spring Security |
| Authentication | JWT |
| API | REST |
| Testing | JUnit 5, Mockito, Spring Boot Test |
| Build Tool | Maven |
| Architecture | Modular monolith (single Spring Boot application) |

Update this section based on actual dependencies.

## 3. Application Architecture

Domain packages divide responsibilities inside the single Spring Boot application.

### Train Service
Responsibilities:
- Train management
- Station management
- Route management
- Route stops
- Coach management
- Fare management
- Train search

### Booking Service
Responsibilities:
- Booking creation
- Seat allocation
- Seat locking
- Reservation expiry
- Booking status management
- Booking cancellation

### Payment Service
Responsibilities:
- Payment initiation
- Payment processing
- Payment status
- Payment idempotency
- Payment failure handling
- Refund processing

Note: Verify these service boundaries against the actual codebase.

## 4. Domain Model

Document the main entities.

### Train Domain
- Train
- Station
- Route
- RouteStop
- Coach
- Seat
- Fare

### Booking Domain
- Booking
- BookingSeat
- Reservation
- BookingStatus

### Payment Domain
- Payment
- PaymentStatus
- Refund

Update entity names according to actual implementation.

## 5. Important Business Workflows

### A. Train Search
1. Customer provides source and destination.
2. System identifies matching routes.
3. System retrieves train details.
4. System calculates applicable fares.
5. System returns available train options.

### B. Booking Workflow
1. Customer selects a train and seat.
2. System validates seat availability.
3. System locks the selected seat.
4. System creates a reservation.
5. Customer initiates payment.
6. Payment result is processed.
7. Booking is confirmed after successful payment.
8. Reservation is released after expiry or failure.

Verify exact ordering and ownership of each step in the implementation.

### C. Payment Workflow
1. Validate payment request.
2. Check idempotency.
3. Initiate payment.
4. Process payment result.
5. Update payment status.
6. Communicate payment outcome to booking.
7. Handle failure and retry scenarios.

### D. Cancellation and Refund
1. Validate cancellation eligibility.
2. Require a matching successful payment.
3. Lock and release the booking's seat reservations.
4. Create a refund payment row linked to the original successful charge.
5. Process the in-process mock outcome and update booking/refund state.
6. Poll pending mock refunds on a schedule; apply terminal outcomes while locking the refund row.

The reconciliation scheduler currently polls only the in-memory mock gateway. The mock outcome endpoint can simulate a provider completing a pending refund. Real-provider callbacks, signature verification, durable event deduplication, and recovery across application restarts remain future work; external provider calls should be paired with a durable outbox or equivalent recovery workflow.

## 6. Concurrency Management

- Payment initiation locks the owned booking with `PESSIMISTIC_WRITE` during the payment transaction.
- Concurrent initiation requests for the same booking are serialized; the second request rechecks `PENDING_PAYMENT` after acquiring the lock.
- Seat and reservation locking remain partial and are tracked as separate concurrency work.

## 7. Planned Kafka Integration (Phase 5)

**Status: Planned; no Kafka integration is present in the current source.** The project remains a modular monolith. Kafka is intended for asynchronous notification processing, not for splitting the current domain packages into separately deployed services.

### Booking confirmation event

The first proposed use case is to notify a consumer after a booking is confirmed by successful payment:

1. `paymentServiceImpl.initiatePayment` receives a successful mock-gateway result and updates payment, booking-seat, and reservation states in its transaction.
2. After setting the booking status to `CONFIRMED` (and only on that success branch, never the automatic-refund branch), the service publishes an internal `BookingConfirmed` application event before returning.
3. A Spring `@TransactionalEventListener(phase = AFTER_COMMIT)` handles the event after the database transaction commits and sends it to a Kafka topic.
4. A consumer in a dedicated notification package logs the confirmation or invokes a placeholder notification service. No email or SMS provider is part of the first implementation.

An initial event should contain only an event ID, booking ID, user ID if the notification needs it, and event timestamp. It must not contain payment credentials, token data, or full JPA entities.

Proposed components: an immutable event DTO in `booking/events`, an application-event publisher call in `paymentServiceImpl`, a Kafka producer/listener in a new `notification` (or similarly named messaging) package, and topic/producer/consumer configuration under a dedicated Kafka configuration package. Topic and consumer-group names should be configurable.

### Transaction safety and delivery limits

`AFTER_COMMIT` prevents publishing when the booking/payment database transaction rolls back. It does not make the database commit and Kafka send atomic: the process can stop after commit but before send, or the broker can remain unavailable. For the first portfolio implementation, use the after-commit listener with bounded retries/error logging and document this delivery gap. If confirmation notifications must be durably delivered, use a transactional outbox: write the event row in the same database transaction, then publish and mark it delivered asynchronously. The outbox adds schema, polling, deduplication, and operational work, so it is a later reliability step rather than a prerequisite for learning the basic integration.

Consumer processing should be idempotent by event ID because Kafka may redeliver messages. Configure bounded retry and a dead-letter path (or an explicitly documented terminal logging policy); do not acknowledge a message as successfully processed when the notification handler failed.

### Minimum validation plan

- Verify successful payment/booking commit leads to one `BookingConfirmed` publication.
- Verify transaction rollback leads to no publication.
- Verify a Kafka consumer receives and processes the serialized event.
- Verify transient consumer failures follow the configured retry policy.
- Verify duplicate event IDs do not repeat notification side effects.

No Kafka producer, consumer, topic, broker configuration, outbox, or Kafka integration test has been implemented yet.

### Ordered implementation steps

1. Add the Spring Kafka dependency and local broker/topic configuration for development; keep the application a modular monolith.
2. Define the immutable event DTO and publish it from the successful confirmation branch in `paymentServiceImpl.initiatePayment`.
3. Add an `AFTER_COMMIT` listener that sends the event to the configured topic and handles producer send failures with bounded retries and clear logs.
4. Add a consumer-group listener and small notification placeholder with event-ID deduplication and bounded retry/dead-letter handling.
5. Add producer transaction-boundary, consumer, retry, and duplicate-delivery tests; document that after-commit publication is not a durable outbox guarantee.

## 8. Database Design

Document:
- Entity relationships.
- Primary keys and foreign keys.
- Unique constraints.
- Indexes.
- Transaction boundaries.
- Database locking strategy.

Add an ER diagram when the relationships are verified.

## 9. Security Architecture

Document:
- JWT authentication.
- Spring Security configuration.
- Authorization rules.
- Role-based access control.
- Password encryption.
- API security.

## 10. Exception Handling

`GlobalExceptionHandler` maps `ResourceNotFoundException` to 404, resource conflicts and business-rule violations to 409, and invalid arguments/request validation to 400. Database integrity violations map to 409; other unexpected persistence failures use the generic 500 response. Service exceptions propagate to this handler; scheduler processing catches individual failures so later reservations continue.

## 11. Testing Strategy

### Unit Tests
- Service layer tests.
- Business logic validation.
- Exception scenarios.

### Integration Tests
- Repository tests.
- REST API tests.
- Payment and booking workflows.
- Database transaction behavior.

### Concurrency Tests
- Simultaneous booking attempts.
- Duplicate payment requests.
- Seat locking and expiry.

## 12. Future Enhancements

- Redis caching.
- Distributed tracing.
- Centralised logging.
- Docker containerisation.
- Kubernetes deployment.
- AWS deployment.
- Monitoring and observability.
- AI-powered train recommendation or customer support.

Only mark features as implemented after verification.
