package com.fitness.bookings.integration;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Skips the test class when TEST_DB_URL does not point to a "_test" database.
 * EnabledIfEnvironmentVariable is not inherited by subclasses, so it is wrapped in an inherited annotation.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@EnabledIfEnvironmentVariable(
        named = "TEST_DB_URL",
        matches = RequiresTestDatabase.URL_PATTERN,
        disabledReason = "Set TEST_DB_URL to a separate PostgreSQL database whose name ends with _test"
)
@interface RequiresTestDatabase {

    String URL_PATTERN = "jdbc:postgresql://[^?]*_test(\\?.*)?";
}
