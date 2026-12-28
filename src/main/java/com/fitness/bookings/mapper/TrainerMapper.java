package com.fitness.bookings.mapper;

import com.fitness.bookings.dto.TrainerRequest;
import com.fitness.bookings.dto.TrainerResponse;
import com.fitness.bookings.dto.WorkoutTypeResponse;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutType;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Component
public class TrainerMapper {

    private final WorkoutTypeMapper workoutTypeMapper;

    public TrainerMapper(WorkoutTypeMapper workoutTypeMapper) {
        this.workoutTypeMapper = workoutTypeMapper;
    }

    public Trainer toEntity(TrainerRequest request, Set<WorkoutType> workoutTypes) {
        return new Trainer(
                request.firstName().trim(),
                request.lastName().trim(),
                request.email().trim().toLowerCase(),
                request.bio() != null ? request.bio().trim() : null,
                workoutTypes
        );
    }

    public TrainerResponse toResponse(Trainer trainer) {
        List<WorkoutTypeResponse> types = trainer.getWorkoutTypes()
                .stream()
                .sorted(Comparator.comparing(WorkoutType::getId))
                .map(workoutTypeMapper::toResponse)
                .toList();

        return new TrainerResponse(
                trainer.getId(),
                trainer.getFirstName(),
                trainer.getLastName(),
                trainer.getEmail(),
                trainer.getBio(),
                types
        );
    }
}
