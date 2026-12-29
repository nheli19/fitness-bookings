package com.fitness.bookings.service;

import com.fitness.bookings.dto.WorkoutTypeRequest;
import com.fitness.bookings.dto.WorkoutTypeResponse;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.WorkoutTypeMapper;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkoutTypeServiceTest {

    @Mock
    private WorkoutTypeRepository workoutTypeRepository;

    private WorkoutTypeService workoutTypeService;

    @BeforeEach
    void setUp() {
        workoutTypeService = new WorkoutTypeService(workoutTypeRepository, new WorkoutTypeMapper());
    }

    @Test
    void getById_shouldReturnWorkoutType_whenExists() {
        WorkoutType workoutType = new WorkoutType("Pilates", "Core workout");
        workoutType.setId(1L);
        when(workoutTypeRepository.findById(1L)).thenReturn(Optional.of(workoutType));

        WorkoutTypeResponse response = workoutTypeService.getById(1L);

        assertEquals(1L, response.id());
        assertEquals("Pilates", response.name());
    }

    @Test
    void getById_shouldThrowNotFound_whenMissing() {
        when(workoutTypeRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> workoutTypeService.getById(99L));
    }

    @Test
    void create_shouldSaveAndReturnWorkoutType_whenNameIsUnique() {
        WorkoutTypeRequest request = new WorkoutTypeRequest("Yoga", "Morning stretch");
        WorkoutType saved = new WorkoutType("Yoga", "Morning stretch");
        saved.setId(1L);

        when(workoutTypeRepository.existsByNameIgnoreCase("Yoga")).thenReturn(false);
        when(workoutTypeRepository.save(any(WorkoutType.class))).thenReturn(saved);

        WorkoutTypeResponse response = workoutTypeService.create(request);

        assertEquals(1L, response.id());
        assertEquals("Yoga", response.name());
        verify(workoutTypeRepository).save(any(WorkoutType.class));
    }

    @Test
    void create_shouldThrowConflict_whenNameAlreadyExists() {
        WorkoutTypeRequest request = new WorkoutTypeRequest("Yoga", "Morning stretch");
        when(workoutTypeRepository.existsByNameIgnoreCase("Yoga")).thenReturn(true);

        assertThrows(BusinessConflictException.class, () -> workoutTypeService.create(request));
        verify(workoutTypeRepository, never()).save(any());
    }

    @Test
    void update_shouldUpdateFields_whenValid() {
        WorkoutType existing = new WorkoutType("Yoga", "Old description");
        existing.setId(1L);
        WorkoutTypeRequest request = new WorkoutTypeRequest("Pilates", "New description");

        when(workoutTypeRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(workoutTypeRepository.existsByNameIgnoreCaseAndIdNot("Pilates", 1L)).thenReturn(false);
        when(workoutTypeRepository.save(any(WorkoutType.class))).thenReturn(existing);

        WorkoutTypeResponse response = workoutTypeService.update(1L, request);

        assertEquals("Pilates", response.name());
        assertEquals("New description", response.description());
    }

    @Test
    void delete_shouldThrowNotFound_whenMissing() {
        when(workoutTypeRepository.existsById(99L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> workoutTypeService.delete(99L));
        verify(workoutTypeRepository, never()).deleteById(any());
    }
}
