package com.fitness.bookings.controller;

import com.fitness.bookings.dto.WorkoutSessionRequest;
import com.fitness.bookings.dto.WorkoutSessionResponse;
import com.fitness.bookings.service.WorkoutSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/workout-sessions")
@Tag(name = "Workout Sessions", description = "Manage group workout sessions, their schedule, and capacity")
public class WorkoutSessionController {

    private final WorkoutSessionService workoutSessionService;

    public WorkoutSessionController(WorkoutSessionService workoutSessionService) {
        this.workoutSessionService = workoutSessionService;
    }

    @GetMapping
    @Operation(summary = "Get all workout sessions")
    public List<WorkoutSessionResponse> getAll() {
        return workoutSessionService.getAll();
    }

    @GetMapping("/available")
    @Operation(summary = "Find upcoming workouts of a given type with available seats")
    public List<WorkoutSessionResponse> findAvailable(
            @RequestParam Long workoutTypeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to
    ) {
        return workoutSessionService.findAvailable(workoutTypeId, from, to);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a workout session by ID")
    public WorkoutSessionResponse getById(@PathVariable Long id) {
        return workoutSessionService.getById(id);
    }

    @PostMapping
    @Operation(summary = "Create a new workout session")
    public ResponseEntity<WorkoutSessionResponse> create(@Valid @RequestBody WorkoutSessionRequest request) {
        WorkoutSessionResponse created = workoutSessionService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing workout session")
    public WorkoutSessionResponse update(@PathVariable Long id, @Valid @RequestBody WorkoutSessionRequest request) {
        return workoutSessionService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a workout session by ID")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        workoutSessionService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
