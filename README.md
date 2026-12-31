# Fitness Bookings API

REST API for managing group fitness classes, trainers, members, and bookings. Built with Java 25, Spring Boot, Spring Data JPA, PostgreSQL, and OpenAPI (Swagger).

## Running locally

Prerequisites: **JDK 25** and **PostgreSQL**.

1. Create a PostgreSQL database named `fitness_db` (default credentials in `src/main/resources/application.properties` are `postgres` / `postgres`).
2. Start the application:
   - Windows: `.\mvnw.cmd spring-boot:run`
   - Linux/macOS: `./mvnw spring-boot:run`
3. Open Swagger UI at `http://localhost:8080/swagger-ui/index.html`.

On startup, `src/main/resources/data.sql` loads sample workout types, trainers, members, and upcoming workout sessions. The script is safe on repeated restarts and does not create duplicate rows.

## Running tests

Run unit and controller tests with `.\mvnw.cmd test` (or `./mvnw test`).

The PostgreSQL integration tests require a separate database whose name ends with `_test` (for example, `fitness_test`) and the `TEST_DB_*` environment variables:

```powershell
$env:TEST_DB_URL = 'jdbc:postgresql://localhost:5432/fitness_test'
$env:TEST_DB_USERNAME = 'postgres'
$env:TEST_DB_PASSWORD = '<your PostgreSQL password>'
.\mvnw.cmd test
```

If `TEST_DB_URL` is not set, the integration tests are skipped automatically.

## API endpoints

| Resource | Endpoints |
| --- | --- |
| **Workout Types** | `GET /api/workout-types`, `GET /api/workout-types/{id}`, `POST /api/workout-types`, `PUT /api/workout-types/{id}`, `DELETE /api/workout-types/{id}` |
| **Trainers** | `GET /api/trainers` (optional `?workoutTypeId`), `GET /api/trainers/{id}`, `POST /api/trainers`, `PUT /api/trainers/{id}`, `DELETE /api/trainers/{id}` |
| **Members** | `GET /api/members`, `GET /api/members/{id}`, `POST /api/members`, `PUT /api/members/{id}`, `DELETE /api/members/{id}` |
| **Workout Sessions** | `GET /api/workout-sessions`, `GET /api/workout-sessions/available` (`?workoutTypeId&from&to`), `GET /api/workout-sessions/{id}`, `POST /api/workout-sessions`, `PUT /api/workout-sessions/{id}`, `DELETE /api/workout-sessions/{id}` |
| **Bookings** | `GET /api/bookings` (optional `?workoutSessionId&memberId&status`), `GET /api/bookings/{id}`, `POST /api/bookings`, `POST /api/bookings/{id}/cancel` |

## Main business rules

- **Trainers and schedule:** A trainer can only lead workout types they are assigned to and cannot have overlapping workout sessions.
- **Session modifications:** Sessions with active bookings cannot be deleted, cannot have their time or workout type changed, and cannot have `maxCapacity` reduced below `bookedCount`.
- **Bookings and waitlist:** Bookings are `CONFIRMED` while free spots exist and `WAITLISTED` when full. Members cannot book sessions that have already started or hold duplicate/overlapping active bookings.
- **FIFO promotion:** When a confirmed booking is cancelled or a session's capacity increases, the earliest waiting member(s) are automatically promoted to `CONFIRMED`.
- **Late cancellations:** Cancelling a confirmed booking less than 24 hours before the session starts records a `5.00` EUR penalty fee by default (override with `LATE_CANCELLATION_FEE_EUR`) and adds it to the member's `totalPenaltyFees`. Cancellations at least 24 hours in advance and all waitlist cancellations are free. Repeating a cancellation returns the existing result without charging another fee.
