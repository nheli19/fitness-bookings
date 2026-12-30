package com.fitness.bookings.integration;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class WorkoutSessionIntegrationTest extends PostgresIntegrationTest {

    private static final String URL = "/api/workout-sessions";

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
        Long id = saveSession(START, 10);
        saveSession(START.plusHours(1), 10);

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
            Long id = saveSession(originalStart, 10);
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

    @Test
    void createIsRejectedWhenStartPassesWhileWaitingForTrainerLock() throws Exception {
        // The first request also warms up the application, so the next one reaches the lock before its start.
        assertThat(create(START, START.plusHours(1))).isEqualTo(201);
        LocalDateTime start = LocalDateTime.now().plusSeconds(3).truncatedTo(ChronoUnit.MICROS);

        MockHttpServletResponse response = sendAndHoldLockUntil(start, "trainers", trainer.getId(),
                () -> mockMvc.perform(post(URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(sessionJson(start, start.plusHours(1), 10)))
                        .andReturn().getResponse());

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Start time must be in the future");
        assertThat(startTimesInDatabase()).containsExactly(START);
    }

    private void assertOnlyOneSucceeded(List<Integer> statuses, int successStatus, int requests) {
        List<Integer> expected = new ArrayList<>(Collections.nCopies(requests - 1, 409));
        expected.add(successStatus);
        assertThat(statuses).containsExactlyInAnyOrderElementsOf(expected);
    }

    private int create(LocalDateTime start, LocalDateTime end) throws Exception {
        return mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionJson(start, end, 10)))
                .andReturn().getResponse().getStatus();
    }

    private int update(Long id, LocalDateTime start, LocalDateTime end) throws Exception {
        return mockMvc.perform(put(URL + "/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionJson(start, end, 10)))
                .andReturn().getResponse().getStatus();
    }

    private List<LocalDateTime> startTimesInDatabase() {
        return jdbcTemplate.queryForList(
                "select start_time from workout_sessions where trainer_id = ? order by start_time",
                LocalDateTime.class, trainer.getId());
    }
}
