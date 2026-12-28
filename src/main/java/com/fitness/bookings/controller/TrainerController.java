package com.fitness.bookings.controller;

import com.fitness.bookings.dto.TrainerRequest;
import com.fitness.bookings.dto.TrainerResponse;
import com.fitness.bookings.service.TrainerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/trainers")
@Tag(name = "Trainers", description = "Manage fitness trainers and their workout types")
public class TrainerController {

    private final TrainerService trainerService;

    public TrainerController(TrainerService trainerService) {
        this.trainerService = trainerService;
    }

    @GetMapping
    @Operation(summary = "Get all trainers, optionally filtered by workout type ID")
    public List<TrainerResponse> getAll(@RequestParam(required = false) Long workoutTypeId) {
        return trainerService.getAll(workoutTypeId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a trainer by ID")
    public TrainerResponse getById(@PathVariable Long id) {
        return trainerService.getById(id);
    }

    @PostMapping
    @Operation(summary = "Create a new trainer")
    public ResponseEntity<TrainerResponse> create(@Valid @RequestBody TrainerRequest request) {
        TrainerResponse created = trainerService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing trainer")
    public TrainerResponse update(@PathVariable Long id, @Valid @RequestBody TrainerRequest request) {
        return trainerService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a trainer by ID")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        trainerService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
