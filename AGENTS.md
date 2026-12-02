# SmartRail Project Notes

## Verified project architecture

- This repository is one Maven Spring Boot application, not a set of independently deployed microservices. `SmartRailApplication` is the single application entry point and enables scheduled tasks. Domain packages divide responsibilities inside the application.
- Java 17 is configured in `pom.xml`; the repository's recorded test output reports a Java 21 runtime. Spring Boot, Spring MVC, Spring Data JPA/Hibernate, PostgreSQL, Spring Security, Auth0 Java JWT, Lombok, Bean Validation, JUnit 5, Mockito, and Testcontainers are dependencies.
- `docker-compose.yml` supplies a PostgreSQL 16 database. The application connection and development defaults are in `src/main/resources/application.properties`; test settings are in `src/test/resources/application.properties`. `database/smartrail_dummy_data.sql` is a PostgreSQL schema/seed script. No migration framework is configured in `pom.xml`.
- `auth` contains users, registration/login, JWT filters, and security configuration. `train` contains trains, stations, route stops, coaches, seats, fares, search/availability, and their REST CRUD operations. `booking` contains bookings, booking seats, reservations, reservation expiry, and booking APIs. `payment` contains persisted payment records, payment APIs and service logic, plus an in-process mock payment gateway/controller.
- The application uses one persistence context/database across these domains. There are no service-discovery, inter-service HTTP clients, message broker, gateway, or separate service deployment definitions in this repository.

## Booking-to-payment flow found in source

1. An authenticated `POST /api/v1/bookings` reaches `bookingController.createBooking` with the authenticated user's principal.
2. `BookingServiceImpl.createBooking` resolves the train and stations, verifies their route order, checks for nonempty/nonduplicate seat IDs and train membership, prices each seat from the matching fare, creates a `PENDING_PAYMENT` booking with booking-seat rows, and calls the reservation service for each seat.
3. `SeatReservationServiceImpl.reserveSeat` locks the seat row pessimistically, queries for overlapping `HELD` (unexpired) or `CONFIRMED` reservations for that travel date/segment, and creates a ten-minute `HELD` reservation.
4. `POST /api/v1/bookings/{bookingId}/payments` locks the booking, rejects a previously used idempotency key, checks booking and reservation state and fare totals, persists a `PENDING` payment, then calls the in-memory `MockPaymentServer` while the database transaction is open.
5. A mock failure marks payment `FAILED`, releases holds, and marks the booking `EXPIRED`. A mock pending result leaves payment and booking pending. Success marks the payment successful, confirms reservations and booking-seat rows, and marks the booking `CONFIRMED`.
6. `SeatReservationExpiryScheduler` runs every 30 seconds. It finds expired held reservations; the service locks each reservation, marks it `EXPIRED`, then locks its booking and marks a still-pending booking `EXPIRED` if it has no remaining active holds.
7. Payment lookup is exposed as `POST /api/v1/bookings/{bookingId}/payments/{idempotencyKey}`. There is no callback/reconciliation flow for pending payments in the inspected source.

## Persistence and concurrency

- `BookingServiceImpl.createBooking`, `SeatReservationServiceImpl.reserveSeat`, `SeatReservationServiceImpl.confirmedBookingAfterPayment`, `SeatReservationServiceImpl.expiredReservation`, and payment initiate/status operations declare transaction boundaries. Train search service is also annotated transactional.
- Pessimistic write locks are defined for individual seats, bookings, reservations, and payment rows. The reservation overlap query correctly uses half-open overlap logic (`existing.from < requested.to` and `existing.to > requested.from`) and ignores expired holds.
- Seat reservation locking is only partially complete: locking a seat row serializes calls that use this same path, but the public reservation API can bypass booking/user/route consistency checks; there is no database exclusion constraint for active segment overlaps; multiple selected seats are locked in request order, so conflicting multi-seat requests can deadlock; and payment/scheduler paths use different lock orders and do not lock all reservation rows during payment confirmation.
- Payment calls an external-effect boundary (currently the in-memory mock gateway) inside a database transaction. A real charge could succeed while the database transaction later rolls back. The success path also checks expiry against a timestamp captured before charging and then calls `SeatReservation.confirm()`, which independently checks the current time; a hold expiring during the charge can therefore cause a rollback after a successful charge. Refund is not implemented.

## Repository conventions observed

- Keep existing package paths and project structure. Package naming/capitalization is inconsistent (`train.Controller`, `train.Entities`, `train.Repository` versus lower-case `auth`, `booking`, and `payment`); do not rename or reorganize packages as part of a focused fix.
- Existing Java types use a mixture of PascalCase and lower/camel-case names, and DTO fields/routes include legacy snake_case spellings. Preserve these names for focused changes unless an explicitly approved API migration requires otherwise.
- Controllers are under each domain's `controller`/`Controller` package; DTOs are separate from JPA entities; repositories extend Spring Data JPA; service interfaces and implementations live in `service`/`Service` packages.
- Lombok is used. Prefer constructor injection and keep dependency fields final where consistent with existing working classes; inspect Lombok constructor behavior before relying on `@RequiredArgsConstructor`.
- The working tree may contain user changes. Inspect `git status` and preserve pre-existing modifications/untracked files. Do not overwrite, revert, or reformat unrelated work.
- Do not modify application code unless the user explicitly asks for implementation. Do not run tests/builds unless the user asks for verification. For a requested change, make the smallest scoped edit, preserve existing APIs where possible, and report exactly what changed and what verification was requested/performed.

## Status from source inspection (2026-11-16)

- **Implemented in source, with caveats:** JWT login filter/validation, a registration service that hashes the password, booking and payment status integration, an in-process mock payment gateway, a periodic held-reservation expiry task, and some pessimistic locking. These are not claims that production authentication, a real payment provider, or robust seat concurrency is complete.
- **Payment tests present:** `PaymentSuccessL1Test`, `PaymentFailureL1Test`, `PaymentExpiryL1Test`, `PaymentDuplicateCallbackL1Test`, and `PaymentConcurrencyL1Test` are Spring Boot/Testcontainers PostgreSQL tests. `MockPaymentServerTest` tests mock gateway idempotency/outcome behavior. `SmartRailApplicationTests` contains a context-load test. Source inspection alone does not establish that these tests currently pass.
- **Not found/unfinished:** cancellation logic (the booking cancel route is a stub), a refund provider/workflow (the service method is a TODO and refund statuses are only state values), pending-payment callback/reconciliation, and tests for auth, booking creation, API-level ownership, and seat-reservation conflicts/expiry through the application API.
- **High-priority source issues to check before feature work:** `BookingServiceImpl` has non-final dependencies with `@RequiredArgsConstructor` and no field injection; `AuthController` and `UserController` have the same Lombok/non-final dependency pattern. Consequently their dependencies are not constructor-injected by Lombok and service methods can fail with null references. Auth registration routes through the affected controller.
- Authentication code creates role authorities, but `securityConfig` only requires authentication for non-public routes and does not restrict administrative train/fare/coach/seat operations by role. User update allows role/password changes and the generic user service stores raw supplied passwords. Booking/payment lookup and the direct reservation endpoint do not verify resource ownership.
- Public registration accepts a caller-supplied role when it is non-null, so the default-to-USER behavior does not prevent a registration request from asking for a privileged role. The `/api/v1/users` create/update routes use the generic service and do not hash supplied passwords. The `AuthController` GET `/login` mapping declares a path variable that is absent from its route; actual login is handled by the security filter on POST.
- The mock payment charge endpoint accepts an outcome in its request and is only appropriate as a development/test facility. Its transaction map is in memory and is lost on restart. The payment service rejects duplicate idempotency keys rather than returning the already-created payment, and payment keys are globally unique in the entity mapping.
- Train search accepts a date but does not use it; coach availability responses report all seats available. The separate availability method overwrites its seat list per coach, removes from a list during enhanced iteration, and receives station-ID-named request parameters that its service interprets as stop-sequence values.
- `BookingServiceImpl` does not reject maintenance seats or validate all route/seat/date/business-state constraints. Its API request parameter is not annotated `@Valid`, despite DTO validation declarations. Booking lookup by ID and cancellation route do not enforce owner checks in the controller/service code inspected.
- Test source contains PostgreSQL Testcontainers tests, but the captured `test-output.txt` is only an incomplete log and includes configuration/runtime details that may not match the current tree. Do not treat it as evidence of a passing current suite.
- The SQL seed schema and JPA model need reconciliation: for example, the SQL `payment` table defines `transaction_reference` and lacks the entity's idempotency/timestamp columns, while the payment entity maps `payment_reference`; the SQL booking-seat `id` is not declared generated although the entity uses `IDENTITY`. `spring.jpa.hibernate.ddl-auto=update` may obscure this drift on a development database.

## Suggested implementation order (approval required)

1. Repair and verify dependency injection for booking and auth controllers/services, then add focused tests.
2. Enforce role authorization for administrative endpoints, hash passwords on every write path, validate request DTOs, and restrict booking/payment/reservation access to the owning user (with a deliberate admin policy).
3. Correct train/seat availability to use travel date and route stop sequences and handle every coach without mutating lists during iteration.
4. Complete cancellation state transitions and reservation release; define payment refund semantics, provider idempotency, retries, and reconciliation before implementing external refunds.
5. Strengthen seat/payment concurrency: consistent lock ordering, lock/recheck reservations during confirmation, robust idempotency semantics, and tests for competing reservations, lock expiry during payment, transaction rollback, and API ownership.
6. Review schema drift between JPA entities, `database/smartrail_dummy_data.sql`, and existing PostgreSQL data; introduce managed migrations before production schema changes.
7. Move database credentials and JWT signing secrets out of committed defaults before deployment.

## Likely files by work area (confirm against current code before editing)

- Dependency wiring/auth: `src/main/java/com/Projects/SmartRailApplication/booking/service/BookingServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/auth/controller/AuthController.java`, `src/main/java/com/Projects/SmartRailApplication/auth/controller/UserController.java`, `src/main/java/com/Projects/SmartRailApplication/auth/service/userServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/auth/service/authService.java`, `src/main/java/com/Projects/SmartRailApplication/auth/security/securityConfig.java`.
- Ownership and booking API: `src/main/java/com/Projects/SmartRailApplication/booking/controller/bookingController.java`, `src/main/java/com/Projects/SmartRailApplication/booking/controller/SeatReservationController.java`, `src/main/java/com/Projects/SmartRailApplication/booking/service/BookingServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/booking/service/SeatReservationServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/payment/paymentController.java`, `src/main/java/com/Projects/SmartRailApplication/payment/paymentServiceImpl.java`.
- Search/availability: `src/main/java/com/Projects/SmartRailApplication/train/Controller/trainSearchController.java`, `src/main/java/com/Projects/SmartRailApplication/train/Service/trainSearchServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/booking/repository/seatReservationRepository.java`.
- Cancellation/refund and payment state: `src/main/java/com/Projects/SmartRailApplication/booking/controller/bookingController.java`, `src/main/java/com/Projects/SmartRailApplication/booking/service/BookingServices.java`, `src/main/java/com/Projects/SmartRailApplication/booking/service/BookingServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/booking/Entities/enums/BookingStatus.java`, `src/main/java/com/Projects/SmartRailApplication/payment/paymentService.java`, `src/main/java/com/Projects/SmartRailApplication/payment/paymentServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/payment/Entities/PaymentStatus.java`, and (for a real provider) payment gateway adapter/DTO/controller files.
- Concurrency: `src/main/java/com/Projects/SmartRailApplication/train/Repository/seatRepository.java`, `src/main/java/com/Projects/SmartRailApplication/booking/repository/bookingRepository.java`, `src/main/java/com/Projects/SmartRailApplication/booking/repository/seatReservationRepository.java`, `src/main/java/com/Projects/SmartRailApplication/booking/service/SeatReservationServiceImpl.java`, `src/main/java/com/Projects/SmartRailApplication/payment/paymentServiceImpl.java`, and `src/main/java/com/Projects/SmartRailApplication/booking/service/SeatReservationExpiryScheduler.java`.
- Tests for changes should be added alongside the related source under `src/test/java/com/Projects/SmartRailApplication/`; existing payment scenarios are under `payment/` and gateway unit tests under `payment/mock/`.


## Documentation Maintenance

After every meaningful implementation:

1. Update PROJECT_STATUS.md with verified feature status.
2. Update ARCHITECTURE.md if system design or workflows change.
3. Add significant changes and decisions to DEVELOPMENT_LOG.md.
4. Record actual test execution results.
5. Never mark a feature completed without code and test verification.
6. Keep documentation concise and avoid duplicating information.
