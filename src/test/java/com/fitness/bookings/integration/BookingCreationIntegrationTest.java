package com.fitness.bookings.integration;

import com.fitness.bookings.dto.WorkoutSessionRequest;
import com.fitness.bookings.entity.Booking;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.entity.Member;
import com.fitness.bookings.repository.BookingRepository;
import com.fitness.bookings.repository.MemberRepository;
import com.fitness.bookings.service.WorkoutSessionService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static com.fitness.bookings.entity.BookingStatus.CANCELLED;
import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.LATE_CANCELLED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class BookingCreationIntegrationTest extends PostgresIntegrationTest {

    private static final int REPETITIONS = 5;

    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private BookingRepository bookingRepository;
    @Autowired
    private WorkoutSessionService workoutSessionService;
    @Autowired
    private TransactionTemplate transaction;

    @Value("${fitness.booking.late-cancellation-fee-eur}")
    private BigDecimal lateCancellationFee;

    private final List<Long> memberIds = new ArrayList<>();

    @AfterEach
    void checkBookedCountsAndDeleteBookings() {
        try {
            assertBookedCountsMatchConfirmedBookings();
        } finally {
            for (Long memberId : memberIds) {
                jdbcTemplate.update("delete from bookings where member_id = ?", memberId);
                memberRepository.deleteById(memberId);
            }
        }
    }

    // Business rules

    @Test
    void confirmsWhileThereAreFreeSpotsAndThenWaitlists() throws Exception {
        Long session = saveSession(START, 1);

        assertThat(statusOf(book(newMember(), session))).isEqualTo(CONFIRMED);
        assertThat(statusOf(book(newMember(), session))).isEqualTo(WAITLISTED);
        assertThat(bookedCount(session)).isEqualTo(1);
    }

    @Test
    void returns404ForMissingMemberOrSession() throws Exception {
        Long session = saveSession(START, 1);

        assertError(book(Long.MAX_VALUE, session), 404, "Member not found");
        assertError(book(newMember(), Long.MAX_VALUE), 404, "Workout session not found");
        assertThat(bookedCount(session)).isZero();
    }

    @Test
    void rejectsSessionThatHasStarted() throws Exception {
        Long session = saveSession(LocalDateTime.now().minusMinutes(1), 1);

        assertError(book(newMember(), session), 409, "already started");
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"CONFIRMED", "WAITLISTED"})
    void rejectsSecondActiveBookingForTheSameSession(BookingStatus activeStatus) throws Exception {
        Long session = saveSession(START, 1);
        Long member = newMemberWithBooking(session, activeStatus);

        assertError(book(member, session), 409, "active booking for this workout session");
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"CONFIRMED", "WAITLISTED"})
    void rejectsBookingThatOverlapsAnActiveOne(BookingStatus activeStatus) throws Exception {
        Long member = newMemberWithBooking(saveSession(START, 1), activeStatus);

        assertError(book(member, saveSession(START.plusMinutes(59), 1)), 409, "active booking at this time");
        assertError(book(member, saveSession(START.minusMinutes(59), 1)), 409, "active booking at this time");
    }

    @Test
    void allowsAdjacentSessions() throws Exception {
        Long member = newMember();

        assertThat(statusOf(book(member, saveSession(START, 1)))).isEqualTo(CONFIRMED);
        assertThat(statusOf(book(member, saveSession(START.plusHours(1), 1)))).isEqualTo(CONFIRMED);
        assertThat(statusOf(book(member, saveSession(START.minusHours(1), 1)))).isEqualTo(CONFIRMED);
    }

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"CANCELLED", "LATE_CANCELLED"})
    void allowsBookingAgainAfterCancellation(BookingStatus cancelledStatus) throws Exception {
        Long session = saveSession(START, 1);
        Long overlappingSession = saveSession(START.plusMinutes(30), 1);
        Long member = newMember();
        saveBooking(member, session, cancelledStatus);
        saveBooking(member, overlappingSession, cancelledStatus);

        assertThat(statusOf(book(member, session))).isEqualTo(CONFIRMED);
    }

    @Test
    void memberWhoCancelsAndBooksAgainGoesToTheEndOfTheQueue() throws Exception {
        Long session = saveSession(START, 1);
        Long first = newMember();
        Long second = newMember();
        long firstBooking = idOf(book(first, session));
        book(second, session);

        assertThat(cancel(firstBooking).getStatus()).isEqualTo(200);

        assertThat(statusOf(book(first, session))).isEqualTo(WAITLISTED);
        assertThat(membersWith(session, CONFIRMED)).containsExactly(second);
    }

    // Concurrent bookings

    @RepeatedTest(REPETITIONS)
    void twoMembersCompetingForTheLastSpotGetOneConfirmedAndOneWaitlisted() throws Exception {
        assertConcurrentBookings(2, 1);
    }

    @RepeatedTest(REPETITIONS)
    void tenMembersCompetingForThreeSpotsGetThreeConfirmedAndSevenWaitlisted() throws Exception {
        assertConcurrentBookings(10, 3);
    }

    @RepeatedTest(REPETITIONS)
    void concurrentDuplicateBookingsCreateOnlyOne() throws Exception {
        Long session = saveSession(START, 5);
        Long member = newMember();

        List<MockHttpServletResponse> responses =
                runConcurrently(Collections.nCopies(4, () -> book(member, session)));

        assertThat(httpStatuses(responses)).containsExactlyInAnyOrder(201, 409, 409, 409);
        assertThat(membersWith(session, CONFIRMED)).containsExactly(member);
    }

    @RepeatedTest(REPETITIONS)
    void concurrentOverlappingBookingsOfOneMemberCreateOnlyOne() throws Exception {
        List<Long> sessions = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            sessions.add(saveSession(START.plusMinutes(10 * i), 1));
        }
        Long member = newMember();

        List<MockHttpServletResponse> responses = runConcurrently(sessions.stream()
                .map(session -> (Callable<MockHttpServletResponse>) () -> book(member, session)).toList());

        assertThat(httpStatuses(responses)).containsExactlyInAnyOrder(201, 409, 409, 409);
    }

    @RepeatedTest(REPETITIONS)
    void concurrentBookingAndCancellationGiveTheSpotToTheNewMember() throws Exception {
        Long session = saveSession(START, 1);
        long existingBooking = idOf(book(newMember(), session));
        Long member = newMember();

        List<MockHttpServletResponse> responses =
                runConcurrently(List.of(() -> book(member, session), () -> cancel(existingBooking)));

        // The new member is either confirmed at once, or waitlisted and then promoted by the cancellation.
        assertThat(httpStatuses(responses)).containsExactly(201, 200);
        assertThat(membersWith(session, CONFIRMED)).containsExactly(member);
        assertThat(membersWith(session, WAITLISTED)).isEmpty();
    }

    @RepeatedTest(REPETITIONS)
    void concurrentBookingAndCapacityDecreaseNeverExceedCapacity() throws Exception {
        Long session = saveSession(START, 2);
        book(newMember(), session);
        Long member = newMember();

        List<MockHttpServletResponse> responses =
                runConcurrently(List.of(() -> book(member, session), () -> changeCapacity(session, 1)));

        boolean decreased = responses.get(1).getStatus() == 200;
        assertThat(responses.get(1).getStatus()).isIn(200, 409);
        assertThat(statusOf(responses.get(0))).isEqualTo(decreased ? WAITLISTED : CONFIRMED);
        assertThat(bookedCount(session)).isEqualTo(decreased ? 1 : 2);
    }

    // Promotion of waiting members when the capacity increases

    @ParameterizedTest
    @CsvSource({"1, 0", "2, 1", "3, 2", "4, 3", "10, 3"})
    void capacityIncreasePromotesWaitingMembersInFifoOrder(int newCapacity, int expectedPromotions) throws Exception {
        Long session = saveSession(START, 1);
        book(newMember(), session);
        List<Long> waiting = bookNewMembers(session, 3);

        MockHttpServletResponse response = changeCapacity(session, newCapacity);

        assertThat(response.getStatus()).isEqualTo(200);
        int bookedCount = JsonPath.read(response.getContentAsString(), "$.bookedCount");
        assertThat(bookedCount).isEqualTo(1 + expectedPromotions);
        assertThat(membersWith(session, CONFIRMED)).endsWith(waiting.subList(0, expectedPromotions).toArray(Long[]::new));
        assertThat(membersWith(session, WAITLISTED)).isEqualTo(waiting.subList(expectedPromotions, 3));
    }

    @ParameterizedTest(name = "increase capacity = {0}")
    @ValueSource(booleans = {false, true})
    void promotionUsesJoinOrderWhenTimestampsGoBackwards(boolean increaseCapacity) throws Exception {
        Long session = saveSession(START, 1);
        long confirmed = idOf(book(newMember(), session));
        long firstWaiting = idOf(book(newMember(), session));
        long secondWaiting = idOf(book(newMember(), session));
        LocalDateTime firstCreatedAt = bookingRepository.findById(firstWaiting).orElseThrow().getCreatedAt();
        jdbcTemplate.update("update bookings set created_at = ? where id = ?",
                firstCreatedAt.minusMinutes(30), secondWaiting);

        MockHttpServletResponse response = increaseCapacity ? changeCapacity(session, 2) : cancel(confirmed);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(bookingRepository.findById(firstWaiting).orElseThrow().getStatus()).isEqualTo(CONFIRMED);
        assertThat(bookingRepository.findById(secondWaiting).orElseThrow().getStatus()).isEqualTo(WAITLISTED);
    }

    @Test
    void promotionSkipsCancelledWaitingMembers() throws Exception {
        Long session = saveSession(START, 1);
        book(newMember(), session);
        long firstWaiting = idOf(book(newMember(), session));
        Long secondWaiting = newMember();
        book(secondWaiting, session);
        cancel(firstWaiting);

        changeCapacity(session, 2);

        assertThat(membersWith(session, CONFIRMED)).endsWith(secondWaiting);
        assertThat(bookingRepository.findById(firstWaiting).orElseThrow().getStatus()).isEqualTo(CANCELLED);
    }

    @Test
    void capacityChangeAndPromotionAreRolledBackTogether() throws Exception {
        Long session = saveSession(START, 1);
        book(newMember(), session);
        List<Long> waiting = bookNewMembers(session, 2);

        transaction.executeWithoutResult(status -> {
            assertThat(workoutSessionService.update(session, new WorkoutSessionRequest(
                    "Yoga", START, START.plusHours(1), 3, trainer.getId(), workoutType.getId())).bookedCount())
                    .isEqualTo(3);
            workoutSessionRepository.flush();
            status.setRollbackOnly();
        });

        assertThat(workoutSessionRepository.findById(session).orElseThrow().getMaxCapacity()).isEqualTo(1);
        assertThat(bookedCount(session)).isEqualTo(1);
        assertThat(membersWith(session, WAITLISTED)).isEqualTo(waiting);
    }

    @RepeatedTest(REPETITIONS)
    void newMemberCannotOvertakeTheQueueDuringCapacityIncrease() throws Exception {
        Long session = saveSession(START, 1);
        book(newMember(), session);
        Long waiting = bookNewMembers(session, 1).getFirst();
        Long newcomer = newMember();

        List<MockHttpServletResponse> responses =
                runConcurrently(List.of(() -> book(newcomer, session), () -> changeCapacity(session, 2)));

        assertThat(httpStatuses(responses)).containsExactly(201, 200);
        assertThat(membersWith(session, CONFIRMED)).endsWith(waiting);
        assertThat(membersWith(session, WAITLISTED)).containsExactly(newcomer);
    }

    @RepeatedTest(REPETITIONS)
    void concurrentCancellationAndCapacityIncreasePromoteTheFirstTwoWaitingMembers() throws Exception {
        Long session = saveSession(START, 1);
        long confirmed = idOf(book(newMember(), session));
        List<Long> waiting = bookNewMembers(session, 3);

        List<MockHttpServletResponse> responses =
                runConcurrently(List.of(() -> cancel(confirmed), () -> changeCapacity(session, 2)));

        assertThat(httpStatuses(responses)).containsExactly(200, 200);
        assertThat(membersWith(session, CONFIRMED)).isEqualTo(waiting.subList(0, 2));
        assertThat(membersWith(session, WAITLISTED)).containsExactly(waiting.get(2));
    }

    @Test
    void concurrentLateCancellationsChargeOnceAndPromoteOnlyTheFirstWaitingMember() throws Exception {
        Long session = saveSession(LocalDateTime.now().plusHours(2).truncatedTo(ChronoUnit.MICROS), 1);
        Long member = newMember();
        long confirmed = idOf(book(member, session));
        long firstWaiting = idOf(book(newMember(), session));
        long secondWaiting = idOf(book(newMember(), session));

        List<MockHttpServletResponse> responses =
                runConcurrently(List.of(() -> cancel(confirmed), () -> cancel(confirmed)));

        assertThat(httpStatuses(responses)).containsExactly(200, 200);
        List<Long> promotedIds = new ArrayList<>();
        for (MockHttpServletResponse response : responses) {
            String body = response.getContentAsString();
            String status = JsonPath.read(body, "$.booking.status");
            Number fee = JsonPath.read(body, "$.booking.penaltyFee");
            Object promoted = JsonPath.read(body, "$.promotedBooking");
            assertThat(status).isEqualTo("LATE_CANCELLED");
            assertThat(new BigDecimal(fee.toString())).isEqualByComparingTo(lateCancellationFee);
            if (promoted != null) {
                Number promotedId = JsonPath.read(body, "$.promotedBooking.id");
                promotedIds.add(promotedId.longValue());
            }
        }
        assertThat(promotedIds).containsExactly(firstWaiting);
        Booking cancelled = bookingRepository.findById(confirmed).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(LATE_CANCELLED);
        assertThat(cancelled.getPenaltyFee()).isEqualByComparingTo(lateCancellationFee);
        assertThat(memberRepository.findById(member).orElseThrow().getTotalPenaltyFees())
                .isEqualByComparingTo(lateCancellationFee);
        assertThat(bookingRepository.findById(firstWaiting).orElseThrow().getStatus()).isEqualTo(CONFIRMED);
        assertThat(bookingRepository.findById(secondWaiting).orElseThrow().getStatus()).isEqualTo(WAITLISTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"trainers", "workout_sessions"})
    void capacityIncreaseIsRejectedWhenSessionStartsWhileWaitingForLock(String lockedTable) throws Exception {
        Long session = saveSession(START, 1);
        book(newMember(), session);
        bookNewMembers(session, 2);
        LocalDateTime start = LocalDateTime.now().plusSeconds(3).truncatedTo(ChronoUnit.MICROS);
        jdbcTemplate.update("update workout_sessions set start_time = ?, end_time = ? where id = ?",
                start, start.plusHours(1), session);
        List<Map<String, Object>> sessionBefore = sessionRow(session);
        List<Map<String, Object>> bookingsBefore = bookingRows(session);
        Long lockedId = lockedTable.equals("trainers") ? trainer.getId() : session;

        MockHttpServletResponse response = sendAndHoldLockUntil(start, lockedTable, lockedId,
                () -> send(put("/api/workout-sessions/{id}", session), sessionJson(start, start.plusHours(1), 3)));

        assertError(response, 409, "The workout session has already started");
        assertThat(sessionRow(session)).isEqualTo(sessionBefore);
        assertThat(bookingRows(session)).isEqualTo(bookingsBefore);
        assertThat(bookedCount(session)).isEqualTo(1);
        assertThat(membersWith(session, WAITLISTED)).hasSize(2);
    }

    private List<Map<String, Object>> sessionRow(Long sessionId) {
        return jdbcTemplate.queryForList("select * from workout_sessions where id = ?", sessionId);
    }

    private List<Map<String, Object>> bookingRows(Long sessionId) {
        return jdbcTemplate.queryForList("select * from bookings where workout_session_id = ? order by id", sessionId);
    }

    private void assertConcurrentBookings(int members, int capacity) throws Exception {
        Long session = saveSession(START, capacity);
        List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
        for (int i = 0; i < members; i++) {
            Long member = newMember();
            requests.add(() -> book(member, session));
        }

        List<BookingStatus> statuses = new ArrayList<>();
        for (MockHttpServletResponse response : runConcurrently(requests)) {
            statuses.add(statusOf(response));
        }

        assertThat(Collections.frequency(statuses, CONFIRMED)).isEqualTo(capacity);
        assertThat(Collections.frequency(statuses, WAITLISTED)).isEqualTo(members - capacity);
        assertThat(bookedCount(session)).isEqualTo(capacity);
        // The spots went to the members who are first in the queue order.
        List<BookingStatus> inQueueOrder = bookingRepository.search(session, null, null)
                .stream().map(Booking::getStatus).toList();
        assertThat(inQueueOrder.subList(0, capacity)).containsOnly(CONFIRMED);
    }

    private void assertBookedCountsMatchConfirmedBookings() {
        List<String> wrongSessions = jdbcTemplate.queryForList("""
                select 'session ' || s.id || ': booked_count=' || s.booked_count || ', confirmed=' || count(b.id)
                from workout_sessions s
                left join bookings b on b.workout_session_id = s.id and b.status = 'CONFIRMED'
                where s.trainer_id = ?
                group by s.id
                having s.booked_count <> count(b.id) or s.booked_count > s.max_capacity
                """, String.class, trainer.getId());
        assertThat(wrongSessions).isEmpty();
    }

    private MockHttpServletResponse book(Long memberId, Long sessionId) throws Exception {
        return send(post("/api/bookings"),
                "{\"memberId\":%d,\"workoutSessionId\":%d}".formatted(memberId, sessionId));
    }

    private MockHttpServletResponse cancel(long bookingId) throws Exception {
        return send(post("/api/bookings/{id}/cancel", bookingId), "");
    }

    private MockHttpServletResponse changeCapacity(Long sessionId, int maxCapacity) throws Exception {
        return send(put("/api/workout-sessions/{id}", sessionId),
                sessionJson(START, START.plusHours(1), maxCapacity));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json))
                .andReturn().getResponse();
    }

    private BookingStatus statusOf(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        return BookingStatus.valueOf(JsonPath.read(response.getContentAsString(), "$.status"));
    }

    private long idOf(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        Number id = JsonPath.read(response.getContentAsString(), "$.id");
        return id.longValue();
    }

    private void assertError(MockHttpServletResponse response, int status, String message) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentAsString()).contains(message);
    }

    private List<Integer> httpStatuses(List<MockHttpServletResponse> responses) {
        return responses.stream().map(MockHttpServletResponse::getStatus).toList();
    }

    private Long newMember() {
        Long id = memberRepository.save(
                new Member("Ana", "Ivanova", UUID.randomUUID() + "@example.com", null)).getId();
        memberIds.add(id);
        return id;
    }

    /** Books the session for new members one after another and returns their ids in that order. */
    private List<Long> bookNewMembers(Long sessionId, int count) throws Exception {
        List<Long> members = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Long member = newMember();
            idOf(book(member, sessionId));
            members.add(member);
        }
        return members;
    }

    /** Uses a session with capacity 1: it is filled by another member first when WAITLISTED is needed. */
    private Long newMemberWithBooking(Long sessionId, BookingStatus status) throws Exception {
        if (status == WAITLISTED) {
            book(newMember(), sessionId);
        }
        Long member = newMember();
        assertThat(statusOf(book(member, sessionId))).isEqualTo(status);
        return member;
    }

    private void saveBooking(Long memberId, Long sessionId, BookingStatus status) {
        bookingRepository.save(new Booking(memberRepository.getReferenceById(memberId),
                workoutSessionRepository.getReferenceById(sessionId), status, START.minusDays(1)));
    }

    private int bookedCount(Long sessionId) {
        return workoutSessionRepository.findById(sessionId).orElseThrow().getBookedCount();
    }

    /** Member ids in the order returned by the booking history query. */
    private List<Long> membersWith(Long sessionId, BookingStatus status) {
        return bookingRepository.search(sessionId, null, status).stream()
                .map(booking -> booking.getMember().getId()).toList();
    }
}
