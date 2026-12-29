package com.fitness.bookings.integration;

import com.fitness.bookings.entity.WorkoutSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Reserves spots directly in separate transactions, the way BookingService will do it. */
class WorkoutSessionCapacityIntegrationTest extends PostgresIntegrationTest {

    private static final String URL = "/api/workout-sessions/";

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void setUpTransaction() {
        transaction = new TransactionTemplate(transactionManager);
    }

    @RepeatedTest(5)
    void onlyOneOfTwoConcurrentTransactionsGetsTheLastSpot() throws Exception {
        Long id = saveSession(START, 2);
        assertThat(reserveSpotIfFree(id)).isTrue();

        List<Boolean> results = runConcurrently(Collections.nCopies(2, () -> reserveSpotIfFree(id)));

        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(bookedCountInDatabase(id)).isEqualTo(2);
    }

    @RepeatedTest(5)
    void concurrentTransactionsNeverExceedCapacity() throws Exception {
        Long id = saveSession(START, 3);

        List<Boolean> results = runConcurrently(Collections.nCopies(8, () -> reserveSpotIfFree(id)));

        assertThat(results).filteredOn(reserved -> reserved).hasSize(3);
        assertThat(bookedCountInDatabase(id)).isEqualTo(3);
    }

    @Test
    void updateWaitsForReservationAndSeesNewBookedCount() throws Exception {
        Long id = saveSession(START, 3);
        assertThat(reserveSpotIfFree(id)).isTrue();

        MockHttpServletResponse response = sendWhileSpotIsBeingReserved(id, put(URL + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(sessionJson(START, START.plusHours(1), 1)));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("Max capacity cannot be less than the booked count: 2");
        assertThat(maxCapacityInDatabase(id)).isEqualTo(3);
        assertThat(bookedCountInDatabase(id)).isEqualTo(2);
    }

    @Test
    void deleteWaitsForReservationAndIsRejected() throws Exception {
        Long id = saveSession(START, 1);

        MockHttpServletResponse response = sendWhileSpotIsBeingReserved(id, delete(URL + id));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("Workout session with bookings cannot be deleted");
        assertThat(bookedCountInDatabase(id)).isEqualTo(1);
    }

    private boolean reserveSpotIfFree(Long id) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            WorkoutSession session = workoutSessionRepository.findByIdForUpdate(id).orElseThrow();
            if (!session.hasFreeSpot()) {
                return false;
            }
            session.reserveSpot();
            return true;
        }));
    }

    /** Sends the request while another transaction holds the session lock, and commits once the request is waiting. */
    private MockHttpServletResponse sendWhileSpotIsBeingReserved(Long id, RequestBuilder request) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<MockHttpServletResponse> response = transaction.execute(status -> {
                workoutSessionRepository.findByIdForUpdate(id).orElseThrow().reserveSpot();
                Future<MockHttpServletResponse> pending =
                        executor.submit(() -> mockMvc.perform(request).andReturn().getResponse());
                waitUntilAnotherTransactionIsBlockedByThisOne();
                return pending;
            });
            return response.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    private void waitUntilAnotherTransactionIsBlockedByThisOne() {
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
        throw new AssertionError("The request did not wait for the workout session lock");
    }

    private int bookedCountInDatabase(Long id) {
        return jdbcTemplate.queryForObject("select booked_count from workout_sessions where id = ?", Integer.class, id);
    }

    private int maxCapacityInDatabase(Long id) {
        return jdbcTemplate.queryForObject("select max_capacity from workout_sessions where id = ?", Integer.class, id);
    }
}
