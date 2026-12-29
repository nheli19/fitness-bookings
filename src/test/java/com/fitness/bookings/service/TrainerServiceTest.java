package com.fitness.bookings.service;

import com.fitness.bookings.dto.TrainerRequest;
import com.fitness.bookings.dto.TrainerResponse;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.TrainerMapper;
import com.fitness.bookings.mapper.WorkoutTypeMapper;
import com.fitness.bookings.repository.TrainerRepository;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TrainerServiceTest {

    @Mock
    private TrainerRepository trainerRepository;

    @Mock
    private WorkoutTypeRepository workoutTypeRepository;

    private TrainerService trainerService;

    @BeforeEach
    void setUp() {
        TrainerMapper trainerMapper = new TrainerMapper(new WorkoutTypeMapper());
        trainerService = new TrainerService(trainerRepository, workoutTypeRepository, trainerMapper);
    }

    @Test
    void create_shouldSaveAndReturnTrainer_whenValid() {
        WorkoutType pilates = new WorkoutType("Pilates", "Core workout");
        pilates.setId(1L);

        TrainerRequest request = new TrainerRequest(
                "Elena", "Petrova", "elena@fitness.bg", "Instructor", Set.of(1L));
        Trainer saved = new Trainer(
                "Elena", "Petrova", "elena@fitness.bg", "Instructor", Set.of(pilates));
        saved.setId(10L);

        when(trainerRepository.existsByEmailIgnoreCase("elena@fitness.bg")).thenReturn(false);
        when(workoutTypeRepository.findAllById(Set.of(1L))).thenReturn(List.of(pilates));
        when(trainerRepository.save(any(Trainer.class))).thenReturn(saved);

        TrainerResponse response = trainerService.create(request);

        assertEquals(10L, response.id());
        assertEquals("Elena", response.firstName());
        assertEquals(1, response.workoutTypes().size());
        assertEquals("Pilates", response.workoutTypes().get(0).name());
    }

    @Test
    void create_shouldThrowConflict_whenEmailAlreadyExists() {
        TrainerRequest request = new TrainerRequest(
                "Elena", "Petrova", "elena@fitness.bg", "Instructor", Set.of(1L));
        when(trainerRepository.existsByEmailIgnoreCase("elena@fitness.bg")).thenReturn(true);

        assertThrows(BusinessConflictException.class, () -> trainerService.create(request));
        verify(trainerRepository, never()).save(any());
    }

    @Test
    void create_shouldThrowNotFound_whenWorkoutTypeDoesNotExist() {
        TrainerRequest request = new TrainerRequest(
                "Elena", "Petrova", "elena@fitness.bg", "Instructor", Set.of(99L));
        when(trainerRepository.existsByEmailIgnoreCase("elena@fitness.bg")).thenReturn(false);
        when(workoutTypeRepository.findAllById(Set.of(99L))).thenReturn(List.of());

        assertThrows(ResourceNotFoundException.class, () -> trainerService.create(request));
        verify(trainerRepository, never()).save(any());
    }

    @Test
    void getById_shouldThrowNotFound_whenMissing() {
        when(trainerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> trainerService.getById(99L));
    }

    @Test
    void getAll_shouldFilterByWorkoutType_whenWorkoutTypeIdProvided() {
        WorkoutType pilates = new WorkoutType("Pilates", "Core workout");
        pilates.setId(1L);
        Trainer trainer = new Trainer(
                "Elena", "Petrova", "elena@fitness.bg", "Instructor", Set.of(pilates));
        trainer.setId(10L);

        when(workoutTypeRepository.existsById(1L)).thenReturn(true);
        when(trainerRepository.findByWorkoutTypesId(1L)).thenReturn(List.of(trainer));

        List<TrainerResponse> result = trainerService.getAll(1L);

        assertEquals(1, result.size());
        assertEquals("Elena", result.get(0).firstName());
    }

    @Test
    void getAll_shouldThrowNotFound_whenFilterWorkoutTypeMissing() {
        when(workoutTypeRepository.existsById(99L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> trainerService.getAll(99L));
    }

    @Test
    void delete_shouldThrowNotFound_whenMissing() {
        when(trainerRepository.existsById(99L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> trainerService.delete(99L));
        verify(trainerRepository, never()).deleteById(any());
    }
}
