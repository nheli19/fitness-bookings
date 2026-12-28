package com.fitness.bookings.service;

import com.fitness.bookings.dto.WorkoutTypeRequest;
import com.fitness.bookings.dto.WorkoutTypeResponse;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.WorkoutTypeMapper;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class WorkoutTypeService {

    private final WorkoutTypeRepository workoutTypeRepository;
    private final WorkoutTypeMapper workoutTypeMapper;

    public WorkoutTypeService(WorkoutTypeRepository workoutTypeRepository, WorkoutTypeMapper workoutTypeMapper) {
        this.workoutTypeRepository = workoutTypeRepository;
        this.workoutTypeMapper = workoutTypeMapper;
    }

    public List<WorkoutTypeResponse> getAll() {
        return workoutTypeRepository.findAll()
                .stream()
                .map(workoutTypeMapper::toResponse)
                .toList();
    }

    public WorkoutTypeResponse getById(Long id) {
        WorkoutType workoutType = workoutTypeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workout type not found with id: " + id));
        return workoutTypeMapper.toResponse(workoutType);
    }

    @Transactional
    public WorkoutTypeResponse create(WorkoutTypeRequest request) {
        String trimmedName = request.name().trim();
        if (workoutTypeRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new BusinessConflictException("Workout type already exists: " + trimmedName);
        }

        WorkoutType workoutType = workoutTypeMapper.toEntity(request);
        WorkoutType saved = workoutTypeRepository.save(workoutType);
        return workoutTypeMapper.toResponse(saved);
    }

    @Transactional
    public WorkoutTypeResponse update(Long id, WorkoutTypeRequest request) {
        WorkoutType existing = workoutTypeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workout type not found with id: " + id));

        String trimmedName = request.name().trim();
        if (workoutTypeRepository.existsByNameIgnoreCaseAndIdNot(trimmedName, id)) {
            throw new BusinessConflictException("Workout type already exists: " + trimmedName);
        }

        existing.setName(trimmedName);
        existing.setDescription(request.description() != null ? request.description().trim() : null);

        WorkoutType updated = workoutTypeRepository.save(existing);
        return workoutTypeMapper.toResponse(updated);
    }

    @Transactional
    public void delete(Long id) {
        if (!workoutTypeRepository.existsById(id)) {
            throw new ResourceNotFoundException("Workout type not found with id: " + id);
        }
        workoutTypeRepository.deleteById(id);
    }
}
