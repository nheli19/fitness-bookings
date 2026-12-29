package com.fitness.bookings.repository;

import com.fitness.bookings.entity.WorkoutSession;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, Long> {

    @EntityGraph(attributePaths = {"trainer", "workoutType"})
    List<WorkoutSession> findAllByOrderByStartTimeAscIdAsc();

    @EntityGraph(attributePaths = {"trainer", "workoutType"})
    @Query("""
            select s from WorkoutSession s
            where s.workoutType.id = :workoutTypeId
              and s.startTime >= :from and s.endTime <= :to
              and s.startTime > :now
              and s.bookedCount < s.maxCapacity
            order by s.startTime, s.id
            """)
    List<WorkoutSession> findAvailable(@Param("workoutTypeId") Long workoutTypeId,
                                       @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                       @Param("now") LocalDateTime now);

    // The row stays locked until the surrounding transaction ends.
    // Lock order: Trainer -> Member -> WorkoutSession, so the workout session is always locked last.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from WorkoutSession s where s.id = :id")
    Optional<WorkoutSession> findByIdForUpdate(@Param("id") Long id);

    // Two sessions overlap when existing.start < new.end and existing.end > new.start,
    // so the END of the new session is passed first, followed by its START.
    boolean existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(
            Long trainerId, LocalDateTime newEndTime, LocalDateTime newStartTime);

    boolean existsByTrainerIdAndStartTimeBeforeAndEndTimeAfterAndIdNot(
            Long trainerId, LocalDateTime newEndTime, LocalDateTime newStartTime, Long id);
}
