package com.fitness.bookings.repository;

import com.fitness.bookings.entity.WorkoutSession;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, Long> {

    @EntityGraph(attributePaths = {"trainer", "workoutType"})
    List<WorkoutSession> findAllByOrderByStartTimeAscIdAsc();

    // Two sessions overlap when existing.start < new.end and existing.end > new.start,
    // so the END of the new session is passed first, followed by its START.
    boolean existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(
            Long trainerId, LocalDateTime newEndTime, LocalDateTime newStartTime);

    boolean existsByTrainerIdAndStartTimeBeforeAndEndTimeAfterAndIdNot(
            Long trainerId, LocalDateTime newEndTime, LocalDateTime newStartTime, Long id);
}
