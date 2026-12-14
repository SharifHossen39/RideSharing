# RideSharing MVP Implementation Plan

> **For agentic workers:** Use the appropriate execution workflow to implement one story at a time. Checkboxes track work; this plan does not authorize implementation or commits by itself.

**Goal:** Deliver the eight PRD API capabilities as a working, explainable Spring Boot backend.

**Architecture:** A feature-packaged modular monolith, with controllers and DTOs, transactional services, JPA repositories and PostgreSQL. Flyway owns the schema; ride-first then driver row locks plus a partial unique index protect assignment.

**Tech stack:** Java 21, existing Spring Boot/Maven project, PostgreSQL, Spring Data JPA, Flyway, validation, JUnit 5, Mockito, PostgreSQL Testcontainers and Springdoc.

**Specifications:** [PRD](../../prd.md) and [architecture](../../architecture.md). Read both before execution. Paths below are relative to the `RideSharing` project root; Java files are under `src/main/java/in/strikes/RideSharing/` unless otherwise stated.

## Global constraints

- Complete stories in order; run each story's tests before moving on. No authentication, acceptance workflow, payment, GPS or other out-of-scope features.
- Customer-provided distance is in kilometres. The base fare and rate are configurable decimals; use stored estimated fares for completed revenue.
- Creation and assignment are separate operations. An assignment changes only a requested ride; availability and state change atomically.
- Keep the caller identity limitation explicit. A customer ID comparison is not authentication.
- Use Flyway and a real PostgreSQL Testcontainer; do not substitute H2 for concurrency verification. Run from PowerShell with `./mvnw.cmd test` (or `./mvnw.cmd "-Dtest=TestClass" test` for a focused class); Docker must be running for integration tests.
- Use architecture §3 for field lengths, numeric bounds, status checks and schema, §5 for API contracts and errors, and §7–8 for lock order and database constraints. The PRD wins if any design conflicts.
- Write a failing meaningful test, run it, make the smallest implementation change, then rerun the focused tests. Retain successful prior tests. No code is supplied by this plan.

## Review focus

1. Two requests competing for one driver must never create two assigned rides — story 6.
2. A losing terminal transition must not release a driver assigned again later — story 7.
3. Changed fare settings must not alter historical revenue — story 8.
4. Concurrent normalized email duplicates must not both persist — stories 2–3.
5. A lock timeout must not be reported as no available driver — story 6.

## Story 1 — Establish the PostgreSQL-backed project foundation

**Objective and scope:** Make the existing skeleton start and test with a migrated PostgreSQL database, without login, using the agreed toolchain.

**Files:** Modify `pom.xml`, `src/main/resources/application.properties`, `src/test/java/in/strikes/RideSharing/RideSharingApplicationTests.java`; create `src/main/resources/db/migration/V1__initial_schema.sql` and `src/test/java/in/strikes/RideSharing/integration/PostgresIntegrationTestBase.java` (or an equivalent shared fixture).

**Interfaces for later stories:** PostgreSQL fixture provides an isolated database with dynamic datasource properties and Flyway enabled; schema exposes `customers`, `drivers` and `rides` columns and constraints exactly as architecture §§3 and 8 describe. Add compatible validation, Flyway PostgreSQL support, springdoc and Testcontainers dependencies; remove both Security dependencies. Preserve the existing main package.

**Acceptance criteria:** Application context starts against Testcontainers PostgreSQL; Flyway creates all three tables, indexes, enum/status checks and foreign keys; Hibernate validates mappings once entities are introduced. Application datasource and fare settings are configurable by documented environment variables; no real credentials are committed. The pre-existing security-named local database URL is replaced with a neutral configurable URL.

**Tests and steps:**

- [ ] Add a PostgreSQL context/migration test, run it and confirm it fails before configuration/migration exists.
- [ ] Create the dependency/configuration and initial migration; check enum constraints, unique references, per-type email uniqueness, distance/fare bounds, nonblank fields, history index and partial assigned-driver uniqueness.
- [ ] Run the context/migration test and `./mvnw.cmd test`; both pass with Docker available. Verify Flyway migration reruns without recreating data and that no security login is installed.

## Story 2 — Customer registration and retrieval (FR-01)

**Objective and scope:** Create and retrieve customers, with validated fields and normalized unique email.

**Files:** Create `customer/Customer.java`, `CustomerRepository.java`, `CustomerService.java`, `CustomerController.java`, `customer/dto/CustomerRequest.java`, `CustomerResponse.java`; create `common/api/ApiExceptionHandler.java`, `ErrorResponse.java` and the minimal domain exceptions needed. Create `src/test/java/in/strikes/RideSharing/customer/CustomerServiceTest.java` and `CustomerApiIntegrationTest.java`.

**Interfaces:** `POST /api/customers` and `GET /api/customers/{customerId}` follow architecture §5. The service offers customer lookup by ID to story 4 and throws a not-found exception for missing IDs. The shared error handler returns stable `{code,message,fieldErrors}` responses.

**Acceptance criteria:** Valid registration returns `201`, ID and customer location; retrieval returns `200`; missing ID returns `404`. Trim and lowercase email consistently; invalid inputs return `400`, duplicate normalized customer email returns `409`, including concurrent requests. Persisted uniqueness is authoritative. A database error not identified as duplicate email is not misreported as one.

**Tests and steps:**

- [ ] Write focused service and HTTP tests for valid registration/retrieval, blank fields, invalid email, absent ID and error format; observe failure.
- [ ] Implement entity, repository, DTOs, service and controller; translate known constraint failures after rollback.
- [ ] Add PostgreSQL integration test using two independent transactions for case/whitespace-equivalent duplicate emails; assert exactly one stored customer and appropriate conflict. Run both test classes and verify pass.

## Story 3 — Driver registration (FR-02)

**Objective and scope:** Register drivers with vehicle details and initial availability.

**Files:** Create `driver/Driver.java`, `DriverAvailability.java`, `DriverRepository.java`, `DriverService.java`, `DriverController.java`, `driver/dto/DriverRequest.java`, `DriverResponse.java`; create `src/test/java/in/strikes/RideSharing/driver/DriverServiceTest.java` and `DriverApiIntegrationTest.java`; extend shared exception handling only where needed.

**Interfaces:** `POST /api/drivers` follows architecture §5. `DriverRepository` exposes a locked lookup by ID and a lowest-ID available-driver selection for story 6; enum values are `AVAILABLE` and `BUSY`.

**Acceptance criteria:** Valid driver has ID, contact and vehicle fields and `AVAILABLE` status. Invalid or missing fields give `400`; normalized duplicate driver email gives `409` even with competing inserts. Customer and driver email uniqueness are independent, as in the PRD.

**Tests and steps:**

- [ ] Add failing unit/HTTP cases for successful registration, initial availability, required vehicle fields and duplicate email.
- [ ] Implement the driver slice and string enum mapping; reuse the shared error contract.
- [ ] Run the driver tests against PostgreSQL, including concurrent duplicates and same email across customer/driver types; assert one driver for the duplicate and pass all tests.

## Story 4 — Request a ride and calculate its fare (FR-03)

**Objective and scope:** Create a requested ride for an existing customer and save its estimated fare; do not assign a driver.

**Files:** Create `ride/Ride.java`, `RideStatus.java`, `RideRepository.java`, `RideService.java`, `RideController.java`, `FareCalculator.java`, `FareProperties.java`, `ride/dto/RideRequest.java`, `RideResponse.java`; extend configuration. Create `src/test/java/in/strikes/RideSharing/ride/FareCalculatorTest.java` and `RideRequestIntegrationTest.java`.

**Interfaces:** `POST /api/rides` accepts `{customerId,pickup,destination,distanceKm}` and returns the ride DTO in architecture §5. `FareCalculator.calculate(BigDecimal distanceKm)` returns a two-decimal `BigDecimal`; configured `base-fare` and `per-km-rate` are validated at startup. `RideService` exposes creation and a response mapping usable by later stories.

**Acceptance criteria:** An existing customer, valid addresses and distance create a unique UUID reference, `REQUESTED` status, no driver, and stored rounded fare. Example settings `50.00`, `10.00` and `5.00` km yield `100.00`. Unknown customer gives `404`; invalid addresses/distance/precision give `400` without a ride. Validate configured fare bounds and calculated range. An unlikely UUID collision causes rollback and bounded fresh-transaction retry as architecture §7 specifies.

**Tests and steps:**

- [ ] Add failing fare tests for example arithmetic, half-up rounding and bounds, and API tests for valid and invalid requests.
- [ ] Implement decimal calculation, configuration binding, ride persistence and request endpoint; verify a request leaves an available driver unchanged.
- [ ] Run unit and PostgreSQL integration tests, including unique reference enforcement and a controlled reference-collision retry; verify pass.

## Story 5 — Cancel a requested ride (partial FR-06)

**Objective and scope:** Add owner-checked cancellation for the requested state; assigned cancellation follows after assignment exists.

**Files:** Modify `ride/RideService.java`, `RideRepository.java`, `RideController.java`, create `ride/dto/CancelRideRequest.java`; create `src/test/java/in/strikes/RideSharing/ride/RequestedCancellationIntegrationTest.java` and extend service tests as needed.

**Interfaces:** `POST /api/rides/{reference}/cancel` takes `{customerId}` and returns a ride DTO. Repository locks the ride by reference; service checks customer existence, ownership and current status after locking.

**Acceptance criteria:** Owner cancels a requested ride to `CANCELLED` with no driver and no availability change; missing customer or ride returns `404`, another customer returns `403`, repeated cancellation returns `409`. Invalid UUID/input returns `400`; all failures leave state unchanged. ID matching is not authentication.

**Tests and steps:**

- [ ] Add failing PostgreSQL/API tests for successful cancellation, unknown identifiers, owner mismatch, invalid UUID and repeated cancellation.
- [ ] Implement locked transition and DTO mapping; preserve response/error contracts.
- [ ] Run requested cancellation tests and prior ride request tests; verify all pass and no driver state changes.

## Story 6 — Assign an available driver safely (FR-04)

**Objective and scope:** Add explicit automatic assignment with database-backed protection against double booking.

**Files:** Modify `ride/RideService.java`, `RideRepository.java`, `RideController.java`, `driver/DriverRepository.java`, shared exception handling; create `src/test/java/in/strikes/RideSharing/ride/DriverAssignmentIntegrationTest.java` and `AssignmentConcurrencyIntegrationTest.java`.

**Interfaces:** `POST /api/rides/{reference}/assign` returns the updated ride. Repository locking follows architecture §7: ride first, then lowest-ID available driver with `FOR UPDATE` and no `SKIP LOCKED`; driver row and ride state commit together.

**Acceptance criteria:** Only requested rides are assignable; success sets one driver `BUSY` and ride `ASSIGNED`. If no driver is available, return `409` without changing the ride. Unknown ride returns `404`; repeated or terminal assignment returns `409`. At most one active ride per driver and one driver per ride under concurrency; partial unique index remains a backstop. Lock timeout/deadlock rolls back and maps to a transient error, not no-driver.

**Tests and steps:**

- [ ] Add failing service/API tests for success, no driver, invalid state and atomic rollback.
- [ ] Implement locking and status/availability updates in one transaction; ensure exceptions are mapped after rollback.
- [ ] With independent connections and bounded barriers, test two rides competing for one driver and two requests for one ride; assert one successful assignment, no duplicate active ride and correct final availability. Directly test partial unique index and lock timeout behavior. Run focused PostgreSQL tests and verify pass.

## Story 7 — Complete or cancel an assigned ride (FR-05 and remaining FR-06)

**Objective and scope:** Release a driver atomically on completion or cancellation, retain ride history, and prevent stale releases.

**Files:** Modify `ride/RideService.java`, `RideController.java`, repository/DTOs if needed; create `src/test/java/in/strikes/RideSharing/ride/RideCompletionIntegrationTest.java`, `AssignedCancellationIntegrationTest.java`, `RideTransitionConcurrencyIntegrationTest.java`.

**Interfaces:** `POST /api/rides/{reference}/complete` and existing cancellation endpoint follow architecture §5. Each locks ride first, then its driver, and rechecks the ride state before mutation.

**Acceptance criteria:** Assigned completion yields `COMPLETED` and `AVAILABLE`; assigned owner cancellation yields `CANCELLED` and `AVAILABLE`; both retain the driver. Requested completion, terminal transitions and wrong owner fail with correct status and no mutation. Two competing terminal operations produce exactly one valid outcome and never release a driver from a later ride.

**Tests and steps:**

- [ ] Add failing tests for successful completion and assigned cancellation, all invalid transitions, missing ride and wrong owner.
- [ ] Implement both transitions and atomic release; retain the historical driver link.
- [ ] Test completion versus cancellation and cancellation versus assignment with independent PostgreSQL transactions, including reassigning the released driver before a stale terminal retry. Assert final statuses, exclusivity and availability. Run focused and prior transition tests.

## Story 8 — Customer history and ride summary (FR-07 / FR-08)

**Objective and scope:** Provide complete customer history and a consistent aggregate of all rides.

**Files:** Modify `ride/RideRepository.java`, `RideService.java`, `RideController.java` or `customer/CustomerController.java`; create `ride/dto/RideSummaryResponse.java`, `src/test/java/in/strikes/RideSharing/ride/RideHistoryIntegrationTest.java`, `RideSummaryIntegrationTest.java`.

**Interfaces:** `GET /api/customers/{customerId}/rides` returns all ride DTOs or `[]`; unknown customer is `404`. `GET /api/rides/summary` returns `{totalRides,completedRides,cancelledRides,totalRevenue}` from one aggregate statement.

**Acceptance criteria:** History contains pickup, destination, stored fare, status and optional retained driver for all statuses, without exposing unrelated contact details. Total counts all rides; completed/cancelled counts match states; revenue sums only stored completed fares, once each. Empty summary is zero. Changing fare settings after a completed ride does not change its recorded fare or revenue.

**Tests and steps:**

- [ ] Add failing tests for unknown and empty history; requested, assigned, completed and cancelled history; empty and mixed summary.
- [ ] Implement query/DTO mapping and a single conditional aggregate with zero defaults.
- [ ] Verify a completed fare remains the same after changing settings for subsequent rides, and cancelled/requested/assigned fares contribute zero. Run history and summary integration tests.

## Story 9 — API documentation and end-to-end assessment verification

**Objective and scope:** Make the finished application understandable and demonstrate the complete assessment journey.

**Files:** Modify `pom.xml` and configuration only if needed for verified springdoc integration; create or update `README.md`; create `src/test/java/in/strikes/RideSharing/integration/AssessmentJourneyIntegrationTest.java`.

**Interfaces:** The OpenAPI document and Swagger UI describe all architecture §5 endpoints, DTOs, statuses and examples; README gives commands and variables for local startup and tests.

**Acceptance criteria:** README explains Java 21, PostgreSQL, Docker/Testcontainers, migrations, configurable fare, example requests, test commands, separate request/assignment, and the unauthenticated customer-ID limitation. OpenAPI and UI load without login. The candidate can explain the architecture, locking, fare and code. No application features beyond the PRD are added.

**Tests and steps:**

- [ ] Add an integration journey registering customer and driver, requesting, assigning, completing, fetching history and checking summary, plus a cancellation branch; assert responses and final stored state.
- [ ] Verify generated OpenAPI and UI endpoints respond; write README using the actual resolved dependency and route details.
- [ ] Run `./mvnw.cmd test` with Docker and confirm all unit, integration and concurrency tests pass. Manually follow the documented local run and one API journey; check the PRD traceability table and record any actual limitations.

## Completion and traceability

Stories 2–8 cover FR-01 through FR-08 respectively (FR-06 spans stories 5 and 7). Story 1 supplies persistence and constraints; story 9 verifies the whole journey and documentation. Completion requires the full suite and local demonstration to pass, not just story checkboxes. No implementation or tests have been run by creating this plan.
