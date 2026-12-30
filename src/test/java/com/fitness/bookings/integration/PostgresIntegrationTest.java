package com.fitness.bookings.integration;

import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.repository.TrainerRepository;
import com.fitness.bookings.repository.WorkoutSessionRepository;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base class for tests that need a real PostgreSQL database.
 * They run only against a separate database whose name ends with "_test".
 * Subclasses must not be @Transactional: every request must commit in its own transaction.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresTestDatabase
@Timeout(60)
abstract class PostgresIntegrationTest {

    static final LocalDateTime START = LocalDateTime.of(2099, 1, 15, 10, 0);
    static final int REQUEST_TIMEOUT_SECONDS = 20;

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected JdbcTemplate jdbcTemplate;
    @Autowired
    protected WorkoutSessionRepository workoutSessionRepository;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private WorkoutTypeRepository workoutTypeRepository;
    @Autowired
    private TransactionTemplate transaction;

    protected WorkoutType workoutType;
    protected Trainer trainer;

    // Dynamic properties override environment variables such as SPRING_DATASOURCE_PASSWORD,
    // so these tests can connect only to the database checked here.
    @DynamicPropertySource
    static void useTestDatabase(DynamicPropertyRegistry registry) {
        String url = System.getenv("TEST_DB_URL");
        if (url == null || !url.matches(RequiresTestDatabase.URL_PATTERN)) {
            throw new IllegalStateException("TEST_DB_URL must point to a database whose name ends with _test");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
    }

    @BeforeEach
    void createTrainerAndWorkoutType() {
        String unique = UUID.randomUUID().toString();
        workoutType = workoutTypeRepository.save(new WorkoutType("Yoga " + unique, null));
        trainer = trainerRepository.save(
                new Trainer("Ana", "Ivanova", unique + "@example.com", null, Set.of(workoutType)));
    }

    @AfterEach
    void deleteOnlyOwnData() {
        if (trainer != null) {
            jdbcTemplate.update("delete from workout_sessions where trainer_id = ?", trainer.getId());
            trainerRepository.deleteById(trainer.getId());
        }
        if (workoutType != null) {
            workoutTypeRepository.deleteById(workoutType.getId());
        }
    }

    protected Long saveSession(LocalDateTime start, int maxCapacity) {
        return workoutSessionRepository.save(
                new WorkoutSession("Yoga", start, start.plusHours(1), maxCapacity, trainer, workoutType)).getId();
    }

    protected String sessionJson(LocalDateTime start, LocalDateTime end, int maxCapacity) {
        return """
                {
                  "title": "Yoga",
                  "startTime": "%s",
                  "endTime": "%s",
                  "maxCapacity": %d,
                  "trainerId": %d,
                  "workoutTypeId": %d
                }
                """.formatted(start, end, maxCapacity, trainer.getId(), workoutType.getId());
    }

    /** Call inside a transaction that holds a lock which another request needs. */
    protected void waitUntilAnotherTransactionIsBlockedByThisOne() {
        long deadline = System.nanoTime() + Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS).toNanos();
        while (System.nanoTime() < deadline) {
            Integer blocked = jdbcTemplate.queryForObject(
                    "select count(*) from pg_locks where not granted and pg_backend_pid() = any(pg_blocking_pids(pid))",
                    Integer.class);
            if (blocked != null && blocked > 0) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
        }
        throw new AssertionError("The request did not wait for the lock");
    }

    /** The request starts waiting for the locked row before the given time and gets the lock only after it. */
    protected <T> T sendAndHoldLockUntil(
            LocalDateTime time, String table, Long id, Callable<T> request) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<T> response = transaction.execute(status -> {
                jdbcTemplate.queryForList("select id from " + table + " where id = ? for update", id);
                Future<T> pending = executor.submit(request);
                waitUntilAnotherTransactionIsBlockedByThisOne();
                assertThat(LocalDateTime.now()).as("the request must be waiting before the start").isBefore(time);
                jdbcTemplate.queryForList("select pg_sleep(?)",
                        Duration.between(LocalDateTime.now(), time).toMillis() / 1000.0 + 0.1);
                assertThat(LocalDateTime.now()).isAfter(time);
                assertThat(pending.isDone()).isFalse();
                return pending;
            });
            return response.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    /** Starts all tasks at the same moment, each in its own thread, and returns their results. */
    protected <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return task.call();
                }));
            }
            assertThat(ready.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
