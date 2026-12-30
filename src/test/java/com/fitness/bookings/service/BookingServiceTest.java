package com.fitness.bookings.service;

import com.fitness.bookings.dto.BookingCancellationResponse;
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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static com.fitness.bookings.entity.BookingStatus.CANCELLED;
import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.LATE_CANCELLED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long SESSION_ID = 2L;
    private static final Long BOOKING_ID = 3L;
    private static final LocalDateTime NOW = LocalDateTime.of(2099, 1, 15, 10, 0);
    private static final Clock CLOCK = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    private static final BigDecimal LATE_FEE = new BigDecimal("7.50");
    private static final LocalDateTime START = NOW.plusDays(1);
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
                bookingRepository, memberRepository, workoutSessionRepository, new BookingMapper(), CLOCK, LATE_FEE);
        member = new Member("Ana", "Ivanova", "ana@example.com", null);
        ReflectionTestUtils.setField(member, "id", MEMBER_ID);
        session = new WorkoutSession("Morning Yoga", START, END, 1, null, null);
        session.setId(SESSION_ID);
    }

    @Test
    void createConfirmsBookingAndReservesSpotWhenSessionHasFreeSpot() {
        givenMemberAndSessionCanBeLocked();
        when(bookingRepository.save(any())).then(returnsFirstArg());

        BookingResponse response = service.create(REQUEST);

        assertThat(response.status()).isEqualTo(CONFIRMED);
        assertThat(response.memberId()).isEqualTo(MEMBER_ID);
        assertThat(response.workoutSessionId()).isEqualTo(SESSION_ID);
        assertThat(response.createdAt()).isEqualTo(NOW);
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
        session.setStartTime(NOW.minusSeconds(1));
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

    @Test
    void cancellationExactlyTwentyFourHoursBeforeStartDoesNotChargeAFee() {
        givenBookingForCancellation(CONFIRMED);

        BookingCancellationResponse response = service.cancel(BOOKING_ID);

        assertThat(response.booking().status()).isEqualTo(CANCELLED);
        assertThat(response.booking().cancelledAt()).isEqualTo(NOW);
        assertThat(response.booking().penaltyFee()).isZero();
        assertThat(member.getTotalPenaltyFees()).isZero();
        assertThat(session.getBookedCount()).isZero();
    }

    @Test
    void confirmedCancellationJustInsideTwentyFourHoursChargesTheConfiguredFee() {
        session.setStartTime(START.minusNanos(1_000));
        givenBookingForCancellation(CONFIRMED);

        BookingCancellationResponse response = service.cancel(BOOKING_ID);

        assertThat(response.booking().status()).isEqualTo(LATE_CANCELLED);
        assertThat(response.booking().cancelledAt()).isEqualTo(NOW);
        assertThat(response.booking().penaltyFee()).isEqualByComparingTo(LATE_FEE);
        assertThat(member.getTotalPenaltyFees()).isEqualByComparingTo(LATE_FEE);
        assertThat(session.getBookedCount()).isZero();
    }

    @Test
    void waitlistCancellationNearTheStartDoesNotChargeAFeeOrReleaseASeat() {
        session.setStartTime(NOW.plusMinutes(15));
        session.reserveSpot();
        givenBookingForCancellation(WAITLISTED);

        BookingCancellationResponse response = service.cancel(BOOKING_ID);

        assertThat(response.booking().status()).isEqualTo(CANCELLED);
        assertThat(response.booking().penaltyFee()).isZero();
        assertThat(member.getTotalPenaltyFees()).isZero();
        assertThat(response.promotedBooking()).isNull();
        assertThat(session.getBookedCount()).isEqualTo(1);
    }

    @Test
    void cancellationAtTheStartTimeKeepsTheBookingAndSeat() {
        session.setStartTime(NOW);
        Booking booking = givenBookingForCancellation(CONFIRMED);

        assertThatThrownBy(() -> service.cancel(BOOKING_ID))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already started");

        assertThat(booking.getStatus()).isEqualTo(CONFIRMED);
        assertThat(member.getTotalPenaltyFees()).isZero();
        assertThat(session.getBookedCount()).isEqualTo(1);
    }

    private Booking givenBookingForCancellation(BookingStatus status) {
        givenMemberAndSessionCanBeLocked();
        if (status == CONFIRMED) {
            session.reserveSpot();
        }
        Booking booking = new Booking(member, session, status, NOW.minusDays(1));
        ReflectionTestUtils.setField(booking, "id", BOOKING_ID);
        BookingRepository.BookingReferences references = mock(BookingRepository.BookingReferences.class);
        when(references.getMemberId()).thenReturn(MEMBER_ID);
        when(references.getWorkoutSessionId()).thenReturn(SESSION_ID);
        when(bookingRepository.findReferences(BOOKING_ID)).thenReturn(Optional.of(references));
        when(bookingRepository.findById(BOOKING_ID)).thenReturn(Optional.of(booking));
        return booking;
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
