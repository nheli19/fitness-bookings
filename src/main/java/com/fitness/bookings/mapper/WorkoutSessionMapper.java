package com.fitness.bookings.mapper;

import com.fitness.bookings.dto.WorkoutSessionRequest;
import com.fitness.bookings.dto.WorkoutSessionResponse;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.entity.WorkoutType;
import org.springframework.stereotype.Component;

@Component
public class WorkoutSessionMapper {

    public WorkoutSession toEntity(WorkoutSessionRequest request, Trainer trainer, WorkoutType workoutType) {
        return new WorkoutSession(
                request.title().trim(),
                request.startTime(),
                request.endTime(),
                request.maxCapacity(),
                trainer,
                workoutType
        );
    }

    public WorkoutSessionResponse toResponse(WorkoutSession workoutSession) {
        Trainer trainer = workoutSession.getTrainer();
        WorkoutType workoutType = workoutSession.getWorkoutType();

        return new WorkoutSessionResponse(
                workoutSession.getId(),
                workoutSession.getTitle(),
                workoutSession.getStartTime(),
                workoutSession.getEndTime(),
                workoutSession.getMaxCapacity(),
                workoutSession.getBookedCount(),
                trainer.getId(),
                trainer.getFirstName() + " " + trainer.getLastName(),
                workoutType.getId(),
                workoutType.getName()
        );
    }
}
