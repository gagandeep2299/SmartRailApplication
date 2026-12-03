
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

The current refund implementation is mock-only. Pending refunds do not yet have a durable reconciliation worker, and real-provider calls require a transactional outbox or equivalent recovery workflow.

## 6. Concurrency Management

- Payment initiation locks the owned booking with `PESSIMISTIC_WRITE` during the payment transaction.
- Concurrent initiation requests for the same booking are serialized; the second request rechecks `PENDING_PAYMENT` after acquiring the lock.
- Seat and reservation locking remain partial and are tracked as separate concurrency work.

## 7. Database Design

Document:
- Entity relationships.
- Primary keys and foreign keys.
- Unique constraints.
- Indexes.
- Transaction boundaries.
- Database locking strategy.

Add an ER diagram when the relationships are verified.

## 8. Security Architecture

Document:
- JWT authentication.
- Spring Security configuration.
- Authorization rules.
- Role-based access control.
- Password encryption.
- API security.

## 9. Exception Handling

`GlobalExceptionHandler` maps `ResourceNotFoundException` to 404, resource conflicts and business-rule violations to 409, and invalid arguments/request validation to 400. Database integrity violations map to 409; other unexpected persistence failures use the generic 500 response. Service exceptions propagate to this handler; scheduler processing catches individual failures so later reservations continue.

## 10. Testing Strategy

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

## 11. Future Enhancements

- Kafka-based asynchronous communication.
- Redis caching.
- Distributed tracing.
- Centralised logging.
- Docker containerisation.
- Kubernetes deployment.
- AWS deployment.
- Monitoring and observability.
- AI-powered train recommendation or customer support.

Only mark features as implemented after verification.
