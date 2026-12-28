package com.fitness.bookings.mapper;

import com.fitness.bookings.dto.WorkoutTypeRequest;
import com.fitness.bookings.dto.WorkoutTypeResponse;
import com.fitness.bookings.entity.WorkoutType;
import org.springframework.stereotype.Component;

@Component
public class WorkoutTypeMapper {

    public WorkoutType toEntity(WorkoutTypeRequest request) {
        return new WorkoutType(
                request.name().trim(),
                request.description() != null ? request.description().trim() : null
        );
    }

    public WorkoutTypeResponse toResponse(WorkoutType workoutType) {
        return new WorkoutTypeResponse(
                workoutType.getId(),
                workoutType.getName(),
                workoutType.getDescription()
        );
    }
}
