package com.fitness.bookings.controller;

import com.fitness.bookings.dto.WorkoutTypeRequest;
import com.fitness.bookings.dto.WorkoutTypeResponse;
import com.fitness.bookings.service.WorkoutTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/workout-types")
@Tag(name = "Workout Types", description = "Manage workout types such as Yoga, Pilates, and HIIT")
public class WorkoutTypeController {

    private final WorkoutTypeService workoutTypeService;

    public WorkoutTypeController(WorkoutTypeService workoutTypeService) {
        this.workoutTypeService = workoutTypeService;
    }

    @GetMapping
    @Operation(summary = "Get all workout types")
    public List<WorkoutTypeResponse> getAll() {
        return workoutTypeService.getAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a workout type by ID")
    public WorkoutTypeResponse getById(@PathVariable Long id) {
        return workoutTypeService.getById(id);
    }

    @PostMapping
    @Operation(summary = "Create a new workout type")
    public ResponseEntity<WorkoutTypeResponse> create(@Valid @RequestBody WorkoutTypeRequest request) {
        WorkoutTypeResponse created = workoutTypeService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing workout type")
    public WorkoutTypeResponse update(@PathVariable Long id, @Valid @RequestBody WorkoutTypeRequest request) {
        return workoutTypeService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a workout type by ID")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        workoutTypeService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
