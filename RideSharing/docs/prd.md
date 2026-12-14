# RideSharing Product Requirements Document

**Status:** Final; assessment assumptions are identified below  
**Source of truth:** Coding Challenge 1: Online Ride-Sharing & Trip Management System, supplied in the request  
**Audience:** Candidate, implementer, and assessment reviewer

## Product overview and vision

RideSharing is a small backend that exposes REST capabilities for registering customers and drivers, requesting and managing rides, reviewing customer history, and obtaining a ride summary. The goal is a correct, understandable end-to-end demonstration of the challenge, not a commercial dispatch platform.

## Business objectives and success measures

- Demonstrate the entire journey from registration through ride request, assignment, completion or cancellation, and reporting.
- Preserve driver availability and ride lifecycle rules even when requests overlap.
- Enable a reviewer to exercise every required capability and verify the results through API responses and persisted data.
- Favor working, maintainable functionality the candidate can explain over unnecessary complexity. The candidate must understand and be able to explain AI-generated code; copying it without understanding does not meet the assessment's expectations.

## Actors

| Actor | Responsibility |
| --- | --- |
| Customer | Register, request a ride, cancel their own eligible ride, and view their ride history. |
| Driver | Register with vehicle details and be available for assignment; an assigned driver is busy until the ride completes or is cancelled. |
| Dispatch/API operator | Invoke automatic driver assignment for a requested ride. The challenge's scenario mentions drivers accepting requests, but its functional requirements specify assignment without a separate acceptance operation; automatic assignment is the agreed MVP interpretation. |
| Administrator or reporting API consumer | Retrieve aggregate ride statistics. A distinct administrator account is not required by the challenge. |
| Assessment reviewer | Exercise the API and verify the candidate understands the implementation. |

## Scope

**In scope:** customer and driver registration; customer retrieval by ID; driver availability; ride request and estimated fare; assignment of an available driver; completion and cancellation; customer history; aggregate summary; validations and consistent errors needed to exercise these operations.

**Out of scope:** live GPS, mapping or external distance services, payment processing, surge pricing, ratings, notifications, microservices, and complex authentication or authorization. A separate driver-acceptance workflow, trip tracking, scheduling, driver self-service availability changes, and editing or deleting accounts are not required for this MVP.

## Functional requirements and acceptance criteria

Requirements marked **Explicit** come from the assessment; details marked **Proposed** are defaults to make its gaps testable. Each story is satisfied only when its acceptance criteria hold.

### FR-01 — Register and retrieve a customer

**Story:** As a customer, I want to register and retrieve my details so that I can request rides.

- **Explicit:** Registration accepts name, email, and phone number; customer email is unique. Retrieve customer information by ID.
- **Proposed acceptance:** Valid registration returns a unique customer ID and the stored details. Blank or invalid required values are rejected. A duplicate normalized customer email is rejected without creating another customer. A known ID returns its customer; an unknown ID returns a not-found error.

### FR-02 — Register a driver

**Story:** As a driver, I want to register my contact and vehicle information so that I can be assigned rides.

- **Explicit:** Registration accepts name, email, phone number, and vehicle information; each driver has a unique email; driver availability is `AVAILABLE` or `BUSY`.
- **Proposed acceptance:** Valid registration returns a unique driver ID and stored information, with initial availability `AVAILABLE`. Missing required data or a duplicate normalized driver email is rejected. Vehicle information consists of nonblank vehicle description and registration number; no separate vehicle registry is required. Email uniqueness is enforced within each actor type; cross-type uniqueness is not specified.

### FR-03 — Request a ride and estimate fare

**Story:** As a registered customer, I want to request a ride from a pickup address to a destination and see its estimated fare.

- **Explicit:** A registered customer supplies pickup and destination addresses; the system calculates an estimated fare using a fixed base fare and distance, assigns a unique reference number, and creates the ride in `REQUESTED` status.
- **Agreed MVP assumption:** The customer supplies a positive estimated distance in kilometres because addresses alone do not provide a distance without a mapping service. The system calculates and stores `base fare + (distance × per-kilometre rate)` using separately configurable fixed values and returns the reference, distance, fare, and status. A sample assessment configuration is base `50.00` and rate `10.00` per km in one documented, unspecified currency; for 5 km the fare is `100.00`. These figures and units are defaults, not challenge requirements. Round the final amount to two decimal places using half-up rounding. No external distance validation is implied.
- An unknown customer, missing/blank addresses, or missing, nonnumeric, nonpositive, or unreasonably large distance is rejected and creates no ride. The implementation must document a finite maximum accepted distance and amount to avoid overflow.

### FR-04 — Assign an available driver

**Story:** As a dispatch operator, I want an available driver assigned to a requested ride so the ride can proceed.

- **Explicit:** Assign an available driver, set that driver to `BUSY`, and return an appropriate message if no driver is available. A driver cannot have more than one active ride.
- **Agreed MVP approach and proposed acceptance:** Assignment applies only to `REQUESTED` rides. When assignment is invoked, the system automatically selects one available driver deterministically, for example the lowest driver ID; selection order is not a business requirement. No separate driver acceptance is required. On success, the ride becomes `ASSIGNED` and includes the driver. If none is available, return a clear conflict response and leave the ride `REQUESTED` and all driver states unchanged. An unknown ride returns not found; an already assigned or terminal ride returns a status conflict.
- Concurrent assignment attempts must preserve the invariant: one driver is assigned to at most one active ride, and a ride has at most one assigned driver. Assignment and availability changes succeed together or have no partial effect. If contention leaves no eligible driver, return the no-driver result; a competing request for the same ride returns a status conflict. The implementation mechanism is an engineering decision.

### FR-05 — Complete an assigned ride

**Story:** As an operator, I want to complete an assigned ride so it is recorded as completed and the driver can serve another customer.

- **Explicit:** Only an assigned ride can be completed; completion changes its status to `COMPLETED` and its driver's availability to `AVAILABLE`.
- **Proposed acceptance:** A successful completion returns the completed ride. The ride status and driver release change together. Completion of a requested, completed, or cancelled ride returns a status conflict and changes neither ride nor driver. An unknown ride returns not found.

### FR-06 — Cancel an eligible ride

**Story:** As a customer, I want to cancel my own requested or assigned ride so that it no longer occupies a driver.

- **Explicit:** Only the customer’s own `REQUESTED` or `ASSIGNED` ride can be cancelled; a completed ride cannot be cancelled. Release an assigned driver when cancelling.
- **Proposed acceptance:** Cancellation includes a customer ID and succeeds only when it matches the ride's owner. A requested ride becomes `CANCELLED` without changing a driver. An assigned ride becomes `CANCELLED`, retains the assigned driver as historical information, and releases that driver to `AVAILABLE` in the same operation. A different customer is rejected, a terminal ride produces a status conflict, and an unknown ride or customer produces not found. Repeating cancellation is a conflict, not a second state change.
- **Identity limitation:** Supplying an ID checks ownership consistency but does not authenticate the caller. The assessment does not specify authentication; real enforcement that the caller is that customer requires an identity mechanism outside this proposed MVP.

### FR-07 — View customer ride history

**Story:** As a customer, I want to see all my requested rides and their outcomes.

- **Explicit:** Return all rides requested by the specified customer, including pickup, destination, fare, driver information, and ride status.
- **Proposed acceptance:** A registered customer receives every one of their rides regardless of status, each with reference number and the required fields. Driver information is absent or null until assignment and remains available for assigned, completed, and previously assigned cancelled rides. A customer with no rides receives an empty list; an unknown customer returns not found. No pagination is required for the assessment.

### FR-08 — Retrieve ride summary

**Story:** As a reporting consumer, I want aggregate counts and revenue so I can understand ride outcomes.

- **Explicit:** Return total rides, completed rides, cancelled rides, and total revenue from completed rides.
- **Proposed acceptance:** Counts cover all stored rides at the time of the request. Total includes `REQUESTED`, `ASSIGNED`, `COMPLETED`, and `CANCELLED`; completed and cancelled counts include only their respective statuses. Revenue is the sum of the stored estimated fare of each currently `COMPLETED` ride, counted once; requested, assigned, and cancelled rides contribute zero. The challenge defines no separate final fare or payment, so revenue is a reporting measure, not proof of payment. With no rides, all counts and revenue are zero. Return internally consistent values for one summary operation.

## Business rules and lifecycle

The assessment explicitly requires registration before requesting a ride; availability before assignment; no multiple active rides per driver; assignment before completion; cancellation only from requested or assigned; completed rides contributing to revenue; and a unique reference for every ride. For this MVP, **active** means `ASSIGNED`: a `REQUESTED` ride has no driver, and completed or cancelled rides are terminal. `ASSIGNED` is the proposed explicit representation of the assessment's assigned state.

| Current state | Operation | Next state | Driver effect |
| --- | --- | --- | --- |
| New | Request | `REQUESTED` | None |
| `REQUESTED` | Assign available driver | `ASSIGNED` | Selected driver becomes `BUSY` |
| `REQUESTED` | Owner cancels | `CANCELLED` | None |
| `ASSIGNED` | Complete | `COMPLETED` | Assigned driver becomes `AVAILABLE` |
| `ASSIGNED` | Owner cancels | `CANCELLED` | Assigned driver becomes `AVAILABLE` |

All other transitions, including reassignment, completing before assignment, or cancelling a terminal ride, are rejected without mutation. Concurrent cancellation, completion, and assignment must yield one valid transition and consistent availability; a losing operation receives an appropriate conflict. A terminal ride cannot release a driver a second time after that driver has taken another ride.

## API capability requirements

The API uses REST and JSON. Exact paths and payload schemas are implementation decisions, but the following capabilities and information must be demonstrable:

| Capability | Input | Successful result |
| --- | --- | --- |
| Register customer | Name, email, phone | Created customer and ID |
| Retrieve customer | Customer ID | Customer details |
| Register driver | Name, email, phone, vehicle details | Created driver, ID, availability |
| Request ride | Customer ID, pickup, destination, estimated distance | Ride reference, fare and `REQUESTED` status |
| Assign driver | Ride identifier | Assigned ride and driver; driver busy |
| Complete ride | Ride identifier | Completed ride; driver available |
| Cancel ride | Ride identifier and owner customer ID | Cancelled ride; assigned driver released if present |
| Customer history | Customer ID | All customer rides with required fields |
| Ride summary | No filters required | Total, completed, cancelled, revenue |

Proposed HTTP semantics: `201 Created` for successful registrations and ride creation, `200 OK` for successful reads and state changes, `400 Bad Request` for malformed or invalid input, `404 Not Found` for unknown resources, and `409 Conflict` for duplicates, invalid state, or no available driver. An ownership mismatch returns `403 Forbidden`; it must not mutate data. Error responses should consistently include a machine-readable code and a concise message. These choices are defaults, not mandated status codes.

## Data requirements

| Concept | Minimum data and behavior |
| --- | --- |
| Customer | Unique ID, name, email, phone. Email unique among customers. |
| Driver | Unique ID, name, email, phone, vehicle description, vehicle registration number, availability. Email unique among drivers. |
| Ride | Unique reference, customer, pickup, destination, estimated distance, estimated fare, status, and optional assigned driver. Preserve driver association after completion or cancellation for history. |
| Fare settings | Separately configurable fixed base and per-kilometre rate, documented with units, currency convention, and rounding. Store the calculated fare with the ride so later configuration changes do not rewrite historical revenue. |

Proposed reference generation: generate a UUID for each ride and enforce uniqueness when storing it; retry on the unlikely collision. The reference is opaque, not a sequence or a security credential. Monetary amounts use exact decimal arithmetic rather than binary floating point. Data must persist across application restarts so histories, availability, and summaries remain meaningful.

## Validation and error handling

- Require nonblank trimmed names, phone numbers, addresses, and vehicle fields; require a syntactically valid nonblank email. Normalize email by trimming and case-folding consistently for uniqueness; preserve or return a documented representation. Avoid an overly restrictive phone format; require a nonblank value.
- Reject invalid identifiers, invalid or out-of-range decimal values, and missing required fields with a useful error. Never create partial records on validation failure.
- Enforce uniqueness and state invariants under concurrent requests, not only in an initial availability check. Reject duplicates and illegal transitions consistently. Do not expose internal stack traces in API responses.
- A failed assignment, completion, or cancellation leaves the ride and driver in their previous consistent states. A conflict caused by a race is reported to the caller, who may retry or refresh the ride.

## Non-functional requirements

- **Correctness and consistency:** Preserve the lifecycle, uniqueness, driver exclusivity, and all-or-nothing effects described above, including concurrent operations.
- **Maintainability:** Keep code and configuration straightforward for a junior/mid-level Java Spring Boot developer; document how to run the application, configure fare values, and exercise the APIs.
- **Testability:** Provide repeatable checks for the happy paths, validation, state conflicts, ownership mismatch, no available driver, summary arithmetic, and competing assignments and terminal operations.
- **Usability:** Return clear, consistent response and error formats. The API should be demonstrable locally without external mapping, payment, or notification services.
- **Privacy and security:** Avoid exposing stack traces or unnecessary customer contact details in unrelated responses. The customer-ID ownership limitation is explicit; production authentication and access control are outside this assessment default.
- **Reliability:** Store records durably across restarts and retain history. No production-scale throughput, availability, or latency targets are specified.

## Assumptions, constraints, and open decisions

The following are **proposed defaults**, not official requirements, and can be changed before implementation:

1. Agreed MVP approach: customers provide estimated distance in km; no map service calculates or verifies it. The base fare and per-kilometre rate are configurable and fixed for each calculation. Illustrative values are `50.00` and `10.00` per km, with a single documented currency convention and half-up rounding to two decimals.
2. A supplied customer ID is used for the MVP ownership check without authentication. This is not proof of identity. If genuine caller identity is required, a minimal authentication decision is needed before implementation.
3. A newly registered driver is available; invoked assignment automatically selects an available driver without a separate acceptance step and is permitted only for a requested ride. `ASSIGNED` is the active state.
4. Customer and driver emails are unique within their respective types; vehicle registration uniqueness is not required. Vehicle details are a description and registration number.
5. The stored estimated fare is the completed-ride revenue amount. No payment, final-fare adjustment, or cancellation charge is implied.
6. UUID references, persistent data, conventional HTTP statuses, and retained historical driver associations are simple implementation-facing defaults, not additional official business rules.

**Open question:** Confirm fare values and currency if the assessment provides them elsewhere; the illustrative values above remain assumptions rather than official policy.

## Risks and edge cases

| Case | Expected outcome |
| --- | --- |
| Two rides compete for one available driver | At most one assignment succeeds; the other receives no-driver or applicable conflict, with no double booking. |
| Two requests assign the same ride | At most one assignment succeeds; the other receives a state conflict. |
| Completion races cancellation | Exactly one terminal outcome wins; driver becomes available once, with no later stale release. |
| Cancellation races assignment | One valid ordering wins: either cancellation with no assignment, or assignment followed by cancellation and release; no cancelled ride leaves a driver busy. |
| No registered/available driver | Clear no-driver response; requested ride remains unchanged. |
| Unknown customer or ride, duplicate email, malformed input | Appropriate not-found, conflict, or validation error; no partial state change. |
| No history or no rides in the system | Empty history for a known customer; summary counts and revenue are zero. |
| Fare precision or settings change | Apply documented decimal rounding when created; summary uses stored fare, not a recalculation. |
| Supplied customer ID is impersonated | Ownership match alone cannot prevent impersonation; document this limitation and do not claim authenticated authorization. |

## Assessment traceability and MVP completion

| Official requirement | Coverage |
| --- | --- |
| Register customer, unique email, retrieve by ID | FR-01 |
| Register driver, unique email, vehicle, availability | FR-02 |
| Request ride, addresses, base-and-distance fare, requested status | FR-03 |
| Assign available driver, one active ride, busy, no-driver message | FR-04; lifecycle and risks |
| Complete assigned ride, completed status, driver available | FR-05; lifecycle |
| Customer cancels own requested/assigned ride, not completed; release driver | FR-06; lifecycle and identity limitation |
| Customer history with pickup, destination, fare, driver and status | FR-07 |
| Total, completed, cancelled and completed-ride revenue | FR-08 |
| Registered customer, available driver, no multiple active rides, assigned before complete, eligible cancellation, completed revenue, unique reference | FR-03–FR-06, FR-08; business rules and data requirements |
| Working backend; candidate understands and explains AI-generated code; avoid unnecessary complexity | Objectives, non-functional requirements, and completion criteria |

The MVP is complete when all eight capabilities are demonstrable through the API; every explicit rule and the agreed defaults pass repeatable checks, including concurrency and reporting edge cases; the application can be run using documented instructions; and the candidate can explain the code and decisions. Assumptions remain visibly distinguished from official requirements.
