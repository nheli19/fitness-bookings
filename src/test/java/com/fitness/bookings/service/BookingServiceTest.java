package com.fitness.bookings.service;

import com.fitness.bookings.dto.BookingRequest;
import com.fitness.bookings.dto.BookingResponse;
import com.fitness.bookings.entity.Booking;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.entity.Member;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.BookingMapper;
import com.fitness.bookings.repository.BookingRepository;
import com.fitness.bookings.repository.MemberRepository;
import com.fitness.bookings.repository.WorkoutSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long SESSION_ID = 2L;
    private static final LocalDateTime START = LocalDateTime.now().plusDays(1).withNano(0);
    private static final LocalDateTime END = START.plusHours(1);
    private static final List<BookingStatus> ACTIVE = List.of(CONFIRMED, WAITLISTED);
    private static final BookingRequest REQUEST = new BookingRequest(MEMBER_ID, SESSION_ID);

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private WorkoutSessionRepository workoutSessionRepository;

    private BookingService service;
    private Member member;
    private WorkoutSession session;

    @BeforeEach
    void setUp() {
        service = new BookingService(
                bookingRepository, memberRepository, workoutSessionRepository, new BookingMapper());
        member = new Member("Ana", "Ivanova", "ana@example.com", null);
        ReflectionTestUtils.setField(member, "id", MEMBER_ID);
        session = new WorkoutSession("Morning Yoga", START, END, 1, null, null);
        session.setId(SESSION_ID);
    }

    @Test
    void createConfirmsBookingAndReservesSpotWhenSessionHasFreeSpot() {
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.save(any())).then(returnsFirstArg());
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

        BookingResponse response = service.create(REQUEST);

        assertThat(response.status()).isEqualTo(CONFIRMED);
        assertThat(response.memberId()).isEqualTo(MEMBER_ID);
        assertThat(response.workoutSessionId()).isEqualTo(SESSION_ID);
        assertThat(response.createdAt()).isBetween(before, LocalDateTime.now());
        assertThat(response.cancelledAt()).isNull();
        assertThat(response.penaltyFee()).isZero();
        assertThat(session.getBookedCount()).isEqualTo(1);
    }

    @Test
    void createWaitlistsBookingAndKeepsBookedCountWhenSessionIsFull() {
        session.reserveSpot();
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.save(any())).then(returnsFirstArg());

        BookingResponse response = service.create(REQUEST);

        assertThat(response.status()).isEqualTo(WAITLISTED);
        assertThat(session.getBookedCount()).isEqualTo(1);
    }

    @Test
    void createThrowsWhenMemberIsMissing() {
        assertCreateFails(ResourceNotFoundException.class, "Member not found with id: 1");
        verify(workoutSessionRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void createThrowsWhenSessionIsMissing() {
        when(memberRepository.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));

        assertCreateFails(ResourceNotFoundException.class, "Workout session not found with id: 2");
    }

    @Test
    void createThrowsWhenSessionHasStarted() {
        session.setStartTime(LocalDateTime.now().minusSeconds(1));
        givenMemberAndSessionCanBeLocked();

        assertCreateFails(BusinessConflictException.class, "already started");
    }

    @Test
    void createThrowsWhenMemberHasActiveBookingForTheSession() {
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.existsByWorkoutSessionIdAndMemberIdAndStatusIn(SESSION_ID, MEMBER_ID, ACTIVE))
                .thenReturn(true);

        assertCreateFails(BusinessConflictException.class, "active booking for this workout session");
    }

    @Test
    void createThrowsWhenMemberHasOverlappingActiveBooking() {
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.hasOverlappingBooking(MEMBER_ID, ACTIVE, START, END)).thenReturn(true);

        assertCreateFails(BusinessConflictException.class, "active booking at this time");
    }

    @Test
    void createLocksMemberThenSessionBeforeCheckingBookings() {
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.save(any())).then(returnsFirstArg());

        service.create(REQUEST);

        InOrder order = inOrder(memberRepository, workoutSessionRepository, bookingRepository);
        order.verify(memberRepository).findByIdForUpdate(MEMBER_ID);
        order.verify(workoutSessionRepository).findByIdForUpdate(SESSION_ID);
        order.verify(bookingRepository)
                .existsByWorkoutSessionIdAndMemberIdAndStatusIn(SESSION_ID, MEMBER_ID, ACTIVE);
        order.verify(bookingRepository).hasOverlappingBooking(MEMBER_ID, ACTIVE, START, END);
        order.verify(bookingRepository).save(any(Booking.class));
    }

    private void givenMemberAndSessionCanBeLocked() {
        when(memberRepository.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));
        when(workoutSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
    }

    private void assertCreateFails(Class<? extends Exception> type, String message) {
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(type).hasMessageContaining(message);
        verify(bookingRepository, never()).save(any());
        assertThat(session.getBookedCount()).isZero();
    }
}
