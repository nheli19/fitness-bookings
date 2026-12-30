package com.fitness.bookings.service;

import com.fitness.bookings.dto.WorkoutSessionRequest;
import com.fitness.bookings.dto.WorkoutSessionResponse;
import com.fitness.bookings.entity.Booking;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BadRequestException;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.WorkoutSessionMapper;
import com.fitness.bookings.repository.BookingRepository;
import com.fitness.bookings.repository.TrainerLockRepository;
import com.fitness.bookings.repository.WorkoutSessionRepository;
import com.fitness.bookings.repository.WorkoutTypeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;

@Service
@Transactional(readOnly = true)
public class WorkoutSessionService {

    private final WorkoutSessionRepository workoutSessionRepository;
    private final TrainerLockRepository trainerLockRepository;
    private final WorkoutTypeRepository workoutTypeRepository;
    private final BookingRepository bookingRepository;
    private final WorkoutSessionMapper workoutSessionMapper;

    public WorkoutSessionService(
            WorkoutSessionRepository workoutSessionRepository,
            TrainerLockRepository trainerLockRepository,
            WorkoutTypeRepository workoutTypeRepository,
            BookingRepository bookingRepository,
            WorkoutSessionMapper workoutSessionMapper
    ) {
        this.workoutSessionRepository = workoutSessionRepository;
        this.trainerLockRepository = trainerLockRepository;
        this.workoutTypeRepository = workoutTypeRepository;
        this.bookingRepository = bookingRepository;
        this.workoutSessionMapper = workoutSessionMapper;
    }

    public List<WorkoutSessionResponse> getAll() {
        return workoutSessionRepository.findAllByOrderByStartTimeAscIdAsc()
                .stream()
                .map(workoutSessionMapper::toResponse)
                .toList();
    }

    public WorkoutSessionResponse getById(Long id) {
        return workoutSessionMapper.toResponse(findSession(id));
    }

    public List<WorkoutSessionResponse> findAvailable(Long workoutTypeId, LocalDateTime from, LocalDateTime to) {
        if (!from.isBefore(to)) {
            throw new BadRequestException("The from time must be before to");
        }
        return workoutSessionRepository.findAvailable(workoutTypeId, from, to, LocalDateTime.now())
                .stream().map(workoutSessionMapper::toResponse).toList();
    }

    @Transactional
    public WorkoutSessionResponse create(WorkoutSessionRequest request) {
        validateTimesAndCapacity(request);
        Trainer trainer = findTrainerForUpdate(request.trainerId());
        // Waiting for the lock can take time, so the start time is checked again with the current time.
        validateStartIsInTheFuture(request);
        WorkoutType workoutType = findWorkoutType(request.workoutTypeId());
        validateTrainerLeadsWorkoutType(trainer, workoutType);

        // The trainer is already locked here, so no other request can add an overlapping session.
        if (workoutSessionRepository.existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(
                trainer.getId(), request.endTime(), request.startTime())) {
            throw trainerOverlap(trainer);
        }

        WorkoutSession workoutSession = workoutSessionMapper.toEntity(request, trainer, workoutType);
        WorkoutSession saved = workoutSessionRepository.save(workoutSession);
        return workoutSessionMapper.toResponse(saved);
    }

    @Transactional
    public WorkoutSessionResponse update(Long id, WorkoutSessionRequest request) {
        if (!workoutSessionRepository.existsById(id)) {
            throw sessionNotFound(id);
        }
        validateTimesAndCapacity(request);

        // Lock order: trainer first, then workout session.
        Trainer trainer = findTrainerForUpdate(request.trainerId());
        WorkoutSession existing = findSessionForUpdate(id);
        // Waiting for the locks can take time, so the start times are checked again with the current time.
        validateNotStarted(existing);
        validateStartIsInTheFuture(request);
        WorkoutType workoutType = findWorkoutType(request.workoutTypeId());
        validateTrainerLeadsWorkoutType(trainer, workoutType);
        validateBookingRestrictions(existing, request, workoutType);

        if (workoutSessionRepository.existsByTrainerIdAndStartTimeBeforeAndEndTimeAfterAndIdNot(
                trainer.getId(), request.endTime(), request.startTime(), id)) {
            throw trainerOverlap(trainer);
        }

        existing.setTitle(request.title().trim());
        existing.setStartTime(request.startTime());
        existing.setEndTime(request.endTime());
        existing.setMaxCapacity(request.maxCapacity());
        existing.setTrainer(trainer);
        existing.setWorkoutType(workoutType);
        promoteWaitingMembers(existing);

        WorkoutSession updated = workoutSessionRepository.save(existing);
        return workoutSessionMapper.toResponse(updated);
    }

    @Transactional
    public void delete(Long id) {
        WorkoutSession existing = findSessionForUpdate(id);
        if (existing.getBookedCount() > 0) {
            throw new BusinessConflictException("Workout session with bookings cannot be deleted");
        }
        try {
            workoutSessionRepository.delete(existing);
            workoutSessionRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessConflictException("Workout session with booking history cannot be deleted");
        }
    }

    // Call only while the session row is locked. Members are not locked here (that would break the lock order)
    // and do not need to be: a waitlisted booking is already active, so confirming it cannot cause an overlap.
    private void promoteWaitingMembers(WorkoutSession workoutSession) {
        while (workoutSession.hasFreeSpot()) {
            Optional<Booking> next = bookingRepository.findFirstByWorkoutSessionIdAndStatusOrderByCreatedAtAscIdAsc(
                    workoutSession.getId(), WAITLISTED);
            if (next.isEmpty()) {
                return;
            }
            workoutSession.reserveSpot();
            next.get().confirm();
        }
    }

    private WorkoutSession findSession(Long id) {
        return workoutSessionRepository.findById(id)
                .orElseThrow(() -> sessionNotFound(id));
    }

    private WorkoutSession findSessionForUpdate(Long id) {
        return workoutSessionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> sessionNotFound(id));
    }

    private Trainer findTrainerForUpdate(Long id) {
        return trainerLockRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found with id: " + id));
    }

    private WorkoutType findWorkoutType(Long id) {
        return workoutTypeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workout type not found with id: " + id));
    }

    private void validateTimesAndCapacity(WorkoutSessionRequest request) {
        validateStartIsInTheFuture(request);
        if (!request.endTime().isAfter(request.startTime())) {
            throw new BadRequestException("End time must be after start time");
        }
        if (request.maxCapacity() < 1) {
            throw new BadRequestException("Max capacity must be at least 1");
        }
    }

    private void validateStartIsInTheFuture(WorkoutSessionRequest request) {
        if (!request.startTime().isAfter(LocalDateTime.now())) {
            throw new BadRequestException("Start time must be in the future");
        }
    }

    private void validateNotStarted(WorkoutSession workoutSession) {
        if (!workoutSession.getStartTime().isAfter(LocalDateTime.now())) {
            throw new BusinessConflictException("The workout session has already started");
        }
    }

    private void validateTrainerLeadsWorkoutType(Trainer trainer, WorkoutType workoutType) {
        boolean leadsWorkoutType = trainer.getWorkoutTypes()
                .stream()
                .anyMatch(type -> type.getId().equals(workoutType.getId()));
        if (!leadsWorkoutType) {
            throw new BusinessConflictException(
                    "Trainer with id " + trainer.getId() + " does not lead workout type: " + workoutType.getName());
        }
    }

    private void validateBookingRestrictions(
            WorkoutSession existing,
            WorkoutSessionRequest request,
            WorkoutType workoutType
    ) {
        if (request.maxCapacity() < existing.getBookedCount()) {
            throw new BusinessConflictException(
                    "Max capacity cannot be less than the booked count: " + existing.getBookedCount());
        }

        boolean timesChanged = !existing.getStartTime().equals(request.startTime())
                || !existing.getEndTime().equals(request.endTime());
        if (existing.getBookedCount() > 0 && timesChanged) {
            throw new BusinessConflictException("Times of a workout session with bookings cannot be changed");
        }

        boolean workoutTypeChanged = !existing.getWorkoutType().getId().equals(workoutType.getId());
        if (existing.getBookedCount() > 0 && workoutTypeChanged) {
            throw new BusinessConflictException("Workout type of a session with bookings cannot be changed");
        }
    }

    private ResourceNotFoundException sessionNotFound(Long id) {
        return new ResourceNotFoundException("Workout session not found with id: " + id);
    }

    private BusinessConflictException trainerOverlap(Trainer trainer) {
        return new BusinessConflictException(
                "Trainer with id " + trainer.getId() + " already has a workout session at this time");
    }
}
