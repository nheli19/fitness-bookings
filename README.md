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
