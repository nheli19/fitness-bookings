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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;

@Service
@Transactional(readOnly = true)
public class BookingService {

    private static final List<BookingStatus> ACTIVE_STATUSES = List.of(CONFIRMED, WAITLISTED);

    private final BookingRepository bookingRepository;
    private final MemberRepository memberRepository;
    private final WorkoutSessionRepository workoutSessionRepository;
    private final BookingMapper bookingMapper;

    public BookingService(BookingRepository bookingRepository, MemberRepository memberRepository,
                          WorkoutSessionRepository workoutSessionRepository, BookingMapper bookingMapper) {
        this.bookingRepository = bookingRepository;
        this.memberRepository = memberRepository;
        this.workoutSessionRepository = workoutSessionRepository;
        this.bookingMapper = bookingMapper;
    }

    public List<BookingResponse> search(Long workoutSessionId, Long memberId, BookingStatus status) {
        return bookingRepository.search(workoutSessionId, memberId, status).stream()
                .map(bookingMapper::toResponse)
                .toList();
    }

    public BookingResponse getById(Long id) {
        return bookingMapper.toResponse(findBooking(id));
    }

    @Transactional
    public BookingResponse create(BookingRequest request) {
        // Lock order: member first, then workout session. All checks run while both locks are held.
        Long memberId = request.memberId();
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found with id: " + memberId));
        Long workoutSessionId = request.workoutSessionId();
        WorkoutSession workout = workoutSessionRepository.findByIdForUpdate(workoutSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Workout session not found with id: " + workoutSessionId));

        // Taken after the locks, so the creation times follow the order in which members join the queue.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        validateBooking(memberId, workout, now);

        BookingStatus status = WAITLISTED;
        if (workout.hasFreeSpot()) {
            workout.reserveSpot();
            status = CONFIRMED;
        }
        Booking saved = bookingRepository.save(new Booking(member, workout, status, now));
        return bookingMapper.toResponse(saved);
    }

    @Transactional
    public BookingCancellationResponse cancel(Long id) {
        BookingRepository.BookingReferences references = bookingRepository.findReferences(id)
                .orElseThrow(() -> bookingNotFound(id));

        // Lock the member before the workout session and load the booking after both locks are held.
        Long memberId = references.getMemberId();
        memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found with id: " + memberId));
        Long workoutSessionId = references.getWorkoutSessionId();
        WorkoutSession workout = workoutSessionRepository.findByIdForUpdate(workoutSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Workout session not found with id: " + workoutSessionId));
        Booking booking = findBooking(id);

        if (booking.getStatus().isCancelled()) {
            return new BookingCancellationResponse(bookingMapper.toResponse(booking), null);
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        if (!workout.getStartTime().isAfter(now)) {
            throw new BusinessConflictException("The workout session has already started");
        }

        BookingResponse promotedBooking = null;
        if (booking.getStatus() == CONFIRMED) {
            workout.releaseSpot();
            promotedBooking = bookingRepository
                    .findFirstByWorkoutSessionIdAndStatusOrderByCreatedAtAscIdAsc(workoutSessionId, WAITLISTED)
                    .map(next -> {
                        workout.reserveSpot();
                        next.confirm();
                        return bookingMapper.toResponse(next);
                    })
                    .orElse(null);
        }
        booking.cancel(now);
        return new BookingCancellationResponse(bookingMapper.toResponse(booking), promotedBooking);
    }

    private void validateBooking(Long memberId, WorkoutSession workout, LocalDateTime now) {
        if (!workout.getStartTime().isAfter(now)) {
            throw new BusinessConflictException("The workout session has already started");
        }
        if (bookingRepository.existsByWorkoutSessionIdAndMemberIdAndStatusIn(
                workout.getId(), memberId, ACTIVE_STATUSES)) {
            throw new BusinessConflictException("The member already has an active booking for this workout session");
        }
        if (bookingRepository.hasOverlappingBooking(
                memberId, ACTIVE_STATUSES, workout.getStartTime(), workout.getEndTime())) {
            throw new BusinessConflictException("The member already has an active booking at this time");
        }
    }

    private Booking findBooking(Long id) {
        return bookingRepository.findById(id).orElseThrow(() -> bookingNotFound(id));
    }

    private ResourceNotFoundException bookingNotFound(Long id) {
        return new ResourceNotFoundException("Booking not found with id: " + id);
    }
}
