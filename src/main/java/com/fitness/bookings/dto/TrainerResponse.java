package com.fitness.bookings.dto;

import java.util.List;

public record TrainerResponse(
        Long id,
        String firstName,
        String lastName,
        String email,
        String bio,
        List<WorkoutTypeResponse> workoutTypes
) {
}
