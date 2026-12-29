package com.fitness.bookings.integration;

import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.repository.TrainerRepository;
import com.fitness.bookings.repository.WorkoutSessionRepository;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Runs only against a separate PostgreSQL database whose name ends with "_test".
 * The class is intentionally not @Transactional: every request must commit in its own transaction.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(
        named = "TEST_DB_URL",
        matches = "jdbc:postgresql://[^?]*_test(\\?.*)?",
        disabledReason = "Set TEST_DB_URL to a separate PostgreSQL database whose name ends with _test"
)
@Timeout(60)
class WorkoutSessionIntegrationTest {

    private static final String URL = "/api/workout-sessions";
    private static final LocalDateTime START = LocalDateTime.of(2099, 1, 15, 10, 0);
    private static final int REQUEST_TIMEOUT_SECONDS = 20;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private WorkoutSessionRepository workoutSessionRepository;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private WorkoutTypeRepository workoutTypeRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private WorkoutType workoutType;
    private Trainer trainer;

    // Dynamic properties override environment variables such as SPRING_DATASOURCE_PASSWORD,
    // so these tests can connect only to the database checked by the condition above.
    @DynamicPropertySource
    static void useTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USERNAME", "postgres"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
    }

    @BeforeEach
    void setUp() {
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

    // The existing session is 10:00-11:00; values are minutes relative to 10:00.
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "same interval, 0, 60",
            "overlaps the beginning, -30, 30",
            "overlaps the end, 30, 90",
            "inside, 15, 45",
            "contains, -15, 75"
    })
    void overlappingSessionIsRejected(String name, int startOffset, int endOffset) throws Exception {
        assertThat(create(START, START.plusHours(1))).isEqualTo(201);

        assertThat(create(START.plusMinutes(startOffset), START.plusMinutes(endOffset))).isEqualTo(409);

        assertThat(startTimesInDatabase()).containsExactly(START);
    }

    @Test
    void adjacentSessionsAreAllowed() throws Exception {
        assertThat(create(START, START.plusHours(1))).isEqualTo(201);

        assertThat(create(START.minusHours(1), START)).isEqualTo(201);
        assertThat(create(START.plusHours(1), START.plusHours(2))).isEqualTo(201);

        assertThat(startTimesInDatabase()).containsExactly(START.minusHours(1), START, START.plusHours(1));
    }

    @Test
    void updateIgnoresOwnIntervalButRejectsOverlapWithAnotherSession() throws Exception {
        Long id = saveSession(START);
        saveSession(START.plusHours(1));

        assertThat(update(id, START.minusMinutes(30), START.plusMinutes(30))).isEqualTo(200);
        assertThat(update(id, START.plusMinutes(30), START.plusMinutes(90))).isEqualTo(409);

        assertThat(startTimesInDatabase()).containsExactly(START.minusMinutes(30), START.plusHours(1));
    }

    @RepeatedTest(5)
    void concurrentCreatesForSameTrainerSaveOnlyOneSession() throws Exception {
        int requests = 6;

        List<Integer> statuses = runConcurrently(
                Collections.nCopies(requests, () -> create(START, START.plusHours(1))));

        assertOnlyOneSucceeded(statuses, 201, requests);
        assertThat(startTimesInDatabase()).containsExactly(START);
    }

    @RepeatedTest(5)
    void concurrentUpdatesToSameTimeChangeOnlyOneSession() throws Exception {
        int requests = 4;
        LocalDateTime target = START.plusDays(30);
        List<LocalDateTime> originalStarts = new ArrayList<>();
        List<Callable<Integer>> updates = new ArrayList<>();
        for (int day = 0; day < requests; day++) {
            LocalDateTime originalStart = START.plusDays(day);
            Long id = saveSession(originalStart);
            originalStarts.add(originalStart);
            updates.add(() -> update(id, target, target.plusHours(1)));
        }

        List<Integer> statuses = runConcurrently(updates);

        assertOnlyOneSucceeded(statuses, 200, requests);
        List<LocalDateTime> startTimes = startTimesInDatabase();
        assertThat(startTimes).hasSize(requests).containsOnlyOnce(target);
        assertThat(startTimes).filteredOn(start -> !start.equals(target))
                .hasSize(requests - 1)
                .doesNotHaveDuplicates()
                .isSubsetOf(originalStarts);
    }

    private void assertOnlyOneSucceeded(List<Integer> statuses, int successStatus, int requests) {
        List<Integer> expected = new ArrayList<>(Collections.nCopies(requests - 1, 409));
        expected.add(successStatus);
        assertThat(statuses).containsExactlyInAnyOrderElementsOf(expected);
    }

    private List<Integer> runConcurrently(List<Callable<Integer>> requests) throws Exception {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(requests.size());
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return request.call();
                }));
            }
            assertThat(ready.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            executor.shutdownNow();
        }
    }

    private int create(LocalDateTime start, LocalDateTime end) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json(start, end)))
                .andReturn().getResponse().getStatus();
    }

    private int update(Long id, LocalDateTime start, LocalDateTime end) throws Exception {
        return mockMvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(json(start, end)))
                .andReturn().getResponse().getStatus();
    }

    private Long saveSession(LocalDateTime start) {
        return workoutSessionRepository.save(
                new WorkoutSession("Yoga", start, start.plusHours(1), 10, trainer, workoutType)).getId();
    }

    private List<LocalDateTime> startTimesInDatabase() {
        return jdbcTemplate.queryForList(
                "select start_time from workout_sessions where trainer_id = ? order by start_time",
                LocalDateTime.class, trainer.getId());
    }

    private String json(LocalDateTime start, LocalDateTime end) {
        return """
                {
                  "title": "Yoga",
                  "startTime": "%s",
                  "endTime": "%s",
                  "maxCapacity": 10,
                  "trainerId": %d,
                  "workoutTypeId": %d
                }
                """.formatted(start, end, trainer.getId(), workoutType.getId());
    }
}
