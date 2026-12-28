package com.fitness.bookings.service;

import com.fitness.bookings.dto.TrainerRequest;
import com.fitness.bookings.dto.TrainerResponse;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.TrainerMapper;
import com.fitness.bookings.repository.TrainerRepository;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class TrainerService {

    private final TrainerRepository trainerRepository;
    private final WorkoutTypeRepository workoutTypeRepository;
    private final TrainerMapper trainerMapper;

    public TrainerService(
            TrainerRepository trainerRepository,
            WorkoutTypeRepository workoutTypeRepository,
            TrainerMapper trainerMapper
    ) {
        this.trainerRepository = trainerRepository;
        this.workoutTypeRepository = workoutTypeRepository;
        this.trainerMapper = trainerMapper;
    }

    public List<TrainerResponse> getAll(Long workoutTypeId) {
        if (workoutTypeId != null) {
            if (!workoutTypeRepository.existsById(workoutTypeId)) {
                throw new ResourceNotFoundException("Workout type not found with id: " + workoutTypeId);
            }
            return trainerRepository.findByWorkoutTypesId(workoutTypeId)
                    .stream()
                    .map(trainerMapper::toResponse)
                    .toList();
        }

        return trainerRepository.findAll()
                .stream()
                .map(trainerMapper::toResponse)
                .toList();
    }

    public TrainerResponse getById(Long id) {
        Trainer trainer = trainerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found with id: " + id));
        return trainerMapper.toResponse(trainer);
    }

    @Transactional
    public TrainerResponse create(TrainerRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (trainerRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessConflictException("Trainer already exists with email: " + normalizedEmail);
        }

        Set<WorkoutType> workoutTypes = resolveWorkoutTypes(request.workoutTypeIds());
        Trainer trainer = trainerMapper.toEntity(request, workoutTypes);
        Trainer saved = trainerRepository.save(trainer);
        return trainerMapper.toResponse(saved);
    }

    @Transactional
    public TrainerResponse update(Long id, TrainerRequest request) {
        Trainer existing = trainerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found with id: " + id));

        String normalizedEmail = request.email().trim().toLowerCase();
        if (trainerRepository.existsByEmailIgnoreCaseAndIdNot(normalizedEmail, id)) {
            throw new BusinessConflictException("Trainer already exists with email: " + normalizedEmail);
        }

        Set<WorkoutType> workoutTypes = resolveWorkoutTypes(request.workoutTypeIds());

        existing.setFirstName(request.firstName().trim());
        existing.setLastName(request.lastName().trim());
        existing.setEmail(normalizedEmail);
        existing.setBio(request.bio() != null ? request.bio().trim() : null);
        existing.setWorkoutTypes(workoutTypes);

        Trainer updated = trainerRepository.save(existing);
        return trainerMapper.toResponse(updated);
    }

    @Transactional
    public void delete(Long id) {
        if (!trainerRepository.existsById(id)) {
            throw new ResourceNotFoundException("Trainer not found with id: " + id);
        }
        trainerRepository.deleteById(id);
    }

    private Set<WorkoutType> resolveWorkoutTypes(Set<Long> workoutTypeIds) {
        if (workoutTypeIds == null || workoutTypeIds.isEmpty()) {
            return new HashSet<>();
        }
        List<WorkoutType> found = workoutTypeRepository.findAllById(workoutTypeIds);
        if (found.size() != workoutTypeIds.size()) {
            throw new ResourceNotFoundException("One or more workout types were not found");
        }
        return new HashSet<>(found);
    }
}
