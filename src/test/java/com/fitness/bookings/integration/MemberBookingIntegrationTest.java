package com.fitness.bookings.integration;

import com.fitness.bookings.entity.Booking;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.entity.Member;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.repository.BookingRepository;
import com.fitness.bookings.repository.MemberRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberBookingIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private TransactionTemplate transactions;

    private final List<Long> memberIds = new ArrayList<>();

    @AfterEach
    void deleteBookingFixtures() {
        for (Long memberId : memberIds) {
            jdbcTemplate.update("delete from bookings where member_id = ?", memberId);
            memberRepository.deleteById(memberId);
        }
    }

    @Test
    void canManageMembersAndRejectDuplicateEmail() throws Exception {
        String email = newEmail();
        String request = "{\"firstName\":\"Ana\",\"lastName\":\"Ivanova\",\"email\":\"%s\"}".formatted(email);
        String created = mockMvc.perform(post("/api/members").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andReturn().getResponse().getContentAsString();
        Number responseId = JsonPath.read(created, "$.id");
        long memberId = responseId.longValue();
        memberIds.add(memberId);

        mockMvc.perform(post("/api/members").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/members/{id}", memberId).contentType(MediaType.APPLICATION_JSON)
                        .content(request.replace("Ana", "Maria")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Maria"));
        mockMvc.perform(delete("/api/members/{id}", memberId)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/members/{id}", memberId)).andExpect(status().isNotFound());
        memberIds.remove(Long.valueOf(memberId));
    }

    @Test
    void promotesTheFirstWaitingMemberOnceAndKeepsTheBookingHistory() throws Exception {
        Long sessionId = saveSession(START, 1);
        long confirmed = saveBooking(sessionId, CONFIRMED, START.minusDays(5));
        long firstWaiting = saveBooking(sessionId, WAITLISTED, START.minusDays(4));
        long secondWaiting = saveBooking(sessionId, WAITLISTED, START.minusDays(3));

        mockMvc.perform(post("/api/bookings/{id}/cancel", confirmed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.status").value("CANCELLED"))
                .andExpect(jsonPath("$.booking.cancelledAt").isNotEmpty())
                .andExpect(jsonPath("$.promotedBooking.id").value((int) firstWaiting))
                .andExpect(jsonPath("$.promotedBooking.status").value("CONFIRMED"));
        mockMvc.perform(post("/api/bookings/{id}/cancel", confirmed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedBooking").isEmpty());
        mockMvc.perform(get("/api/bookings/{id}", secondWaiting))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITLISTED"));
        mockMvc.perform(get("/api/bookings")
                        .param("memberId", memberIds.getFirst().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
        assertThat(workoutSessionRepository.findById(sessionId).orElseThrow().getBookedCount()).isEqualTo(1);
    }

    @Test
    void aFullWorkoutBecomesAvailableWhenTheConfirmedMemberCancels() throws Exception {
        Long sessionId = saveSession(START, 1);
        Long bookingId = saveBooking(sessionId, CONFIRMED, START.minusDays(3));

        availability().andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedBooking").isEmpty());
        availability().andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].bookedCount").value(0));
        mockMvc.perform(delete("/api/workout-sessions/{id}", sessionId)).andExpect(status().isConflict());
        mockMvc.perform(delete("/api/members/{id}", memberIds.getFirst())).andExpect(status().isConflict());
    }

    private org.springframework.test.web.servlet.ResultActions availability() throws Exception {
        return mockMvc.perform(get("/api/workout-sessions/available")
                        .param("workoutTypeId", workoutType.getId().toString())
                        .param("from", START.toString())
                        .param("to", START.plusHours(1).toString()))
                .andExpect(status().isOk());
    }

    private Long saveBooking(Long sessionId, BookingStatus status, LocalDateTime createdAt) {
        Long memberId = memberRepository.save(new Member("Ana", "Ivanova", newEmail(), null)).getId();
        memberIds.add(memberId);
        return transactions.execute(transaction -> {
            Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow();
            WorkoutSession session = workoutSessionRepository.findByIdForUpdate(sessionId).orElseThrow();
            if (status == CONFIRMED) {
                session.reserveSpot();
            }
            return bookingRepository.save(new Booking(member, session, status, createdAt)).getId();
        });
    }

    private String newEmail() {
        return UUID.randomUUID() + "@example.com";
    }
}
