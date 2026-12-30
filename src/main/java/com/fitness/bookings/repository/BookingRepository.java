package com.fitness.bookings.repository;

import com.fitness.bookings.entity.Booking;
import com.fitness.bookings.entity.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByMemberId(Long memberId);

    boolean existsByWorkoutSessionIdAndMemberIdAndStatusIn(
            Long workoutSessionId, Long memberId, Collection<BookingStatus> statuses);

    // Booking IDs are assigned in join order while the workout session is locked.
    Optional<Booking> findFirstByWorkoutSessionIdAndStatusOrderByIdAsc(
            Long workoutSessionId, BookingStatus status);

    @Query("""
            select b.member.id as memberId, b.workoutSession.id as workoutSessionId
            from Booking b where b.id = :id
            """)
    Optional<BookingReferences> findReferences(@Param("id") Long id);

    @Query("""
            select (count(b) > 0) from Booking b
            where b.member.id = :memberId and b.status in :activeStatuses
              and b.workoutSession.startTime < :endTime and b.workoutSession.endTime > :startTime
            """)
    boolean hasOverlappingBooking(@Param("memberId") Long memberId,
                                  @Param("activeStatuses") Collection<BookingStatus> activeStatuses,
                                  @Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);

    @Query("""
            select b from Booking b
            where (:workoutSessionId is null or b.workoutSession.id = :workoutSessionId)
              and (:memberId is null or b.member.id = :memberId)
              and (:status is null or b.status = :status)
            order by b.createdAt, b.id
            """)
    List<Booking> search(@Param("workoutSessionId") Long workoutSessionId, @Param("memberId") Long memberId,
                         @Param("status") BookingStatus status);

    interface BookingReferences {
        Long getMemberId();

        Long getWorkoutSessionId();
    }
}
