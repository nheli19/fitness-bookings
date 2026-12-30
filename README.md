# fitness-bookings
Java Spring Boot backend API for a fitness booking system (university team project)

## Local verification

Use JDK 25 and PostgreSQL. The application uses the `fitness_db` database by default.
Run the application with `.\mvnw.cmd spring-boot:run` on Windows or
`./mvnw spring-boot:run` on Linux and macOS. Swagger UI is available at
`http://localhost:8080/swagger-ui/index.html`.

Create a separate database named `fitness_test` in PostgreSQL for the integration tests.
The application context smoke test uses the standard datasource configuration. The
PostgreSQL integration tests use the `TEST_DB_*` environment variables and require a
database name ending with `_test`.

```powershell
$env:TEST_DB_URL = 'jdbc:postgresql://localhost:5432/fitness_test'
$env:TEST_DB_USERNAME = 'postgres'
$env:TEST_DB_PASSWORD = '<your PostgreSQL password>'
.\mvnw.cmd test
```

## Booking cancellations

Cancelling a confirmed booking less than 24 hours before the session starts records a
5.00 EUR penalty by default. Override the amount with the `LATE_CANCELLATION_FEE_EUR`
environment variable. Confirmed bookings cancelled at least 24 hours before the
session and all waitlist cancellations are free.

The cancellation response includes the booking status and penalty fee. A late fee
also appears in the member's `totalPenaltyFees`. Repeating a cancellation returns
the existing result without adding another fee.
