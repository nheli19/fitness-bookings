package com.fitness.bookings.dto;

import java.time.LocalDateTime;

public record WorkoutSessionResponse(
        Long id,
        String title,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int maxCapacity,
        int bookedCount,
        Long trainerId,
        String trainerName,
        Long workoutTypeId,
        String workoutTypeName
) {
}
