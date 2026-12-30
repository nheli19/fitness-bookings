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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.fitness.bookings.entity.BookingStatus.CONFIRMED;
import static com.fitness.bookings.entity.BookingStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkoutSessionServiceTest {

    private static final Long SESSION_ID = 1L;
    private static final Long TRAINER_ID = 10L;
    private static final Long TYPE_ID = 20L;
    private static final LocalDateTime START = LocalDateTime.now().plusDays(1).withNano(0);
    private static final LocalDateTime END = START.plusHours(1);

    @Mock
    private WorkoutSessionRepository workoutSessionRepository;
    @Mock
    private TrainerLockRepository trainerLockRepository;
    @Mock
    private WorkoutTypeRepository workoutTypeRepository;
    @Mock
    private BookingRepository bookingRepository;

    private WorkoutSessionService service;
    private WorkoutType yoga;
    private Trainer trainer;
    private WorkoutSession session;

    @BeforeEach
    void setUp() {
        service = new WorkoutSessionService(
                workoutSessionRepository, trainerLockRepository, workoutTypeRepository, bookingRepository,
                new WorkoutSessionMapper());

        yoga = new WorkoutType("Yoga", null);
        yoga.setId(TYPE_ID);
        trainer = new Trainer("Ana", "Ivanova", "ana@example.com", null, Set.of(yoga));
        trainer.setId(TRAINER_ID);
        session = new WorkoutSession("Morning Yoga", START, END, 10, trainer, yoga);
        session.setId(SESSION_ID);
    }

    @Test
    void getAllReturnsMappedSessions() {
        when(workoutSessionRepository.findAllByOrderByStartTimeAscIdAsc()).thenReturn(List.of(session));

        assertThat(service.getAll()).containsExactly(new WorkoutSessionResponse(
                SESSION_ID, "Morning Yoga", START, END, 10, 0, TRAINER_ID, "Ana Ivanova", TYPE_ID, "Yoga"));
    }

    @Test
    void getByIdReturnsSession() {
        givenSessionExists();

        assertThat(service.getById(SESSION_ID).id()).isEqualTo(SESSION_ID);
    }

    @Test
    void getByIdThrowsWhenSessionIsMissing() {
        assertThatThrownBy(() -> service.getById(SESSION_ID)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createSavesSessionWithTrimmedTitleAndNoBookings() {
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        WorkoutSessionResponse response = service.create(request("  Evening Yoga  ", START, END, 5));

        assertThat(response.title()).isEqualTo("Evening Yoga");
        assertThat(response.maxCapacity()).isEqualTo(5);
        assertThat(response.bookedCount()).isZero();
        assertThat(response.trainerId()).isEqualTo(TRAINER_ID);
        assertThat(response.workoutTypeId()).isEqualTo(TYPE_ID);
    }

    @Test
    void createThrowsWhenTrainerIsMissing() {
        assertCreateFails(request(START, END, 10), ResourceNotFoundException.class, "Trainer not found");
    }

    @Test
    void createThrowsWhenWorkoutTypeIsMissing() {
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));

        assertCreateFails(request(START, END, 10), ResourceNotFoundException.class, "Workout type not found");
    }

    @Test
    void createThrowsWhenTrainerDoesNotLeadWorkoutType() {
        trainer.setWorkoutTypes(Set.of());
        givenTrainerAndTypeExist();

        assertCreateFails(request(START, END, 10), BusinessConflictException.class, "does not lead");
    }

    @Test
    void createThrowsWhenStartIsNotInTheFuture() {
        LocalDateTime past = LocalDateTime.now().minusMinutes(1);

        assertCreateFails(request(past, END, 10), BadRequestException.class, "Start time");
    }

    @Test
    void createThrowsWhenStartPassesWhileWaitingForLock() {
        LocalDateTime start = LocalDateTime.now().plusSeconds(1);
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenAnswer(invocation -> {
            while (!LocalDateTime.now().isAfter(start)) {
                Thread.sleep(20);
            }
            return Optional.of(trainer);
        });

        assertCreateFails(request(start, END, 10), BadRequestException.class, "Start time must be in the future");
    }

    @Test
    void createThrowsWhenEndEqualsStart() {
        assertCreateFails(request(START, START, 10), BadRequestException.class, "End time");
    }

    @Test
    void createThrowsWhenEndIsBeforeStart() {
        assertCreateFails(request(START, START.minusMinutes(1), 10), BadRequestException.class, "End time");
    }

    @Test
    void createThrowsWhenCapacityIsNotPositive() {
        assertCreateFails(request(START, END, 0), BadRequestException.class, "Max capacity");
    }

    @Test
    void createThrowsWhenTrainerHasOverlappingSession() {
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(TRAINER_ID, END, START))
                .thenReturn(true);

        assertCreateFails(request(START, END, 10), BusinessConflictException.class, "already has a workout session");
    }

    @Test
    void updateChangesAllEditableFields() {
        WorkoutType pilates = new WorkoutType("Pilates", null);
        pilates.setId(21L);
        Trainer other = new Trainer("Mira", "Petrova", "mira@example.com", null, Set.of(pilates));
        other.setId(11L);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        when(trainerLockRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(other));
        when(workoutTypeRepository.findById(21L)).thenReturn(Optional.of(pilates));
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        WorkoutSessionResponse response = service.update(SESSION_ID, new WorkoutSessionRequest(
                " Pilates ", START.plusDays(1), END.plusDays(1), 7, 11L, 21L));

        assertThat(response).isEqualTo(new WorkoutSessionResponse(
                SESSION_ID, "Pilates", START.plusDays(1), END.plusDays(1), 7, 0,
                11L, "Mira Petrova", 21L, "Pilates"));
    }

    @Test
    void updateThrowsWhenSessionIsMissing() {
        assertUpdateFails(request(START, END, 10), ResourceNotFoundException.class, "Workout session not found");
    }

    @Test
    void updateValidatesTimes() {
        givenSessionIdExists();

        assertUpdateFails(request(START, START, 10), BadRequestException.class, "End time");
    }

    @Test
    void updateThrowsWhenTrainerDoesNotLeadWorkoutType() {
        trainer.setWorkoutTypes(Set.of());
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();

        assertUpdateFails(request(START, END, 10), BusinessConflictException.class, "does not lead");
    }

    @Test
    void updateChecksOverlapExcludingCurrentSession() {
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.existsByTrainerIdAndStartTimeBeforeAndEndTimeAfterAndIdNot(
                TRAINER_ID, END, START, SESSION_ID)).thenReturn(true);

        assertUpdateFails(request(START, END, 10), BusinessConflictException.class, "already has a workout session");
        verify(workoutSessionRepository, never())
                .existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(any(), any(), any());
    }

    @Test
    void updateThrowsWhenCapacityDropsBelowBookedCount() {
        reserveSpots(3);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();

        assertUpdateFails(request(START, END, 2), BusinessConflictException.class, "booked count");
    }

    @Test
    void updateAllowsCapacityEqualToBookedCountWhenTimesAreUnchanged() {
        reserveSpots(3);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        WorkoutSessionResponse response = service.update(SESSION_ID, request("Renamed", START, END, 3));

        assertThat(response.title()).isEqualTo("Renamed");
        assertThat(response.maxCapacity()).isEqualTo(3);
        assertThat(response.bookedCount()).isEqualTo(3);
    }

    @Test
    void updatePromotesWaitingMembersInQueueOrderUntilSessionIsFull() {
        session.setMaxCapacity(1);
        reserveSpots(1);
        Booking first = waitingBooking();
        Booking second = waitingBooking();
        Booking third = waitingBooking();
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();
        when(bookingRepository.findFirstByWorkoutSessionIdAndStatusOrderByCreatedAtAscIdAsc(SESSION_ID, WAITLISTED))
                .thenReturn(Optional.of(first))
                .thenReturn(Optional.of(second))
                .thenReturn(Optional.of(third));
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        WorkoutSessionResponse response = service.update(SESSION_ID, request(START, END, 3));

        assertThat(response.bookedCount()).isEqualTo(3);
        assertThat(first.getStatus()).isEqualTo(CONFIRMED);
        assertThat(second.getStatus()).isEqualTo(CONFIRMED);
        assertThat(third.getStatus()).isEqualTo(WAITLISTED);
    }

    @Test
    void updateThrowsWhenSessionHasStarted() {
        session.setStartTime(LocalDateTime.now().minusSeconds(1));
        givenSessionIdExists();
        givenSessionCanBeLocked();
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));

        assertUpdateFails(request(START, END, 20), BusinessConflictException.class, "already started");
        assertThat(session.getMaxCapacity()).isEqualTo(10);
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void updateThrowsWhenNewStartPassesWhileWaitingForLock() {
        LocalDateTime newStart = LocalDateTime.now().plusSeconds(1);
        givenSessionIdExists();
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));
        when(workoutSessionRepository.findByIdForUpdate(SESSION_ID)).thenAnswer(invocation -> {
            while (!LocalDateTime.now().isAfter(newStart)) {
                Thread.sleep(20);
            }
            return Optional.of(session);
        });

        assertUpdateFails(request(newStart, END, 10), BadRequestException.class, "Start time");
        assertThat(session.getStartTime()).isEqualTo(START);
    }

    @Test
    void updateDoesNotLookForWaitingMembersWhenSessionStaysFull() {
        session.setMaxCapacity(1);
        reserveSpots(1);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        service.update(SESSION_ID, request("Renamed", START, END, 1));

        verifyNoInteractions(bookingRepository);
    }

    @Test
    void updateThrowsWhenStartChangesAndSessionHasBookings() {
        reserveSpots(1);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();

        assertUpdateFails(request(START.plusMinutes(5), END, 10), BusinessConflictException.class, "Times");
    }

    @Test
    void updateThrowsWhenEndChangesAndSessionHasBookings() {
        reserveSpots(1);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();

        assertUpdateFails(request(START, END.plusMinutes(5), 10), BusinessConflictException.class, "Times");
    }

    @Test
    void updateThrowsWhenTrainerIsMissing() {
        givenSessionIdExists();

        assertUpdateFails(request(START, END, 10), ResourceNotFoundException.class, "Trainer not found");
    }

    @Test
    void updateThrowsWhenWorkoutTypeIsMissing() {
        givenSessionIdExists();
        givenSessionCanBeLocked();
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));

        assertUpdateFails(request(START, END, 10), ResourceNotFoundException.class, "Workout type not found");
    }

    @Test
    void updateThrowsWhenStartIsInThePast() {
        givenSessionIdExists();

        assertUpdateFails(request(LocalDateTime.now().minusMinutes(1), END, 10),
                BadRequestException.class, "Start time");
    }

    @Test
    void updateThrowsWhenCapacityIsNotPositive() {
        givenSessionIdExists();

        assertUpdateFails(request(START, END, 0), BadRequestException.class, "Max capacity must be at least 1");
    }

    @Test
    void updateThrowsWhenWorkoutTypeChangesAndSessionHasBookings() {
        WorkoutType pilates = new WorkoutType("Pilates", null);
        pilates.setId(21L);
        trainer.setWorkoutTypes(Set.of(yoga, pilates));
        reserveSpots(1);
        givenSessionIdExists();
        givenSessionCanBeLocked();
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));
        when(workoutTypeRepository.findById(21L)).thenReturn(Optional.of(pilates));

        assertUpdateFails(new WorkoutSessionRequest("Morning Yoga", START, END, 10, TRAINER_ID, 21L),
                BusinessConflictException.class, "Workout type of a session with bookings");
    }

    @Test
    void createLocksTrainerBeforeCheckingOverlap() {
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        service.create(request(START, END, 10));

        InOrder order = inOrder(trainerLockRepository, workoutSessionRepository);
        order.verify(trainerLockRepository).findByIdForUpdate(TRAINER_ID);
        order.verify(workoutSessionRepository)
                .existsByTrainerIdAndStartTimeBeforeAndEndTimeAfter(TRAINER_ID, END, START);
        order.verify(workoutSessionRepository).save(any());
    }

    @Test
    void updateLocksTrainerThenSessionBeforeCheckingOverlap() {
        givenSessionIdExists();
        givenSessionCanBeLocked();
        givenTrainerAndTypeExist();
        when(workoutSessionRepository.save(any())).then(returnsFirstArg());

        service.update(SESSION_ID, request(START, END, 10));

        InOrder order = inOrder(trainerLockRepository, workoutSessionRepository);
        order.verify(trainerLockRepository).findByIdForUpdate(TRAINER_ID);
        order.verify(workoutSessionRepository).findByIdForUpdate(SESSION_ID);
        order.verify(workoutSessionRepository)
                .existsByTrainerIdAndStartTimeBeforeAndEndTimeAfterAndIdNot(TRAINER_ID, END, START, SESSION_ID);
        order.verify(workoutSessionRepository).save(any());
    }

    @Test
    void updateThrowsWhenSessionIsDeletedBeforeItIsLocked() {
        givenSessionIdExists();
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));

        assertUpdateFails(request(START, END, 10), ResourceNotFoundException.class, "Workout session not found");
    }

    @Test
    void deleteRemovesSessionWithoutBookings() {
        givenSessionCanBeLocked();

        service.delete(SESSION_ID);

        verify(workoutSessionRepository).delete(session);
    }

    @Test
    void deleteThrowsWhenSessionHasBookings() {
        reserveSpots(1);
        givenSessionCanBeLocked();

        assertThatThrownBy(() -> service.delete(SESSION_ID)).isInstanceOf(BusinessConflictException.class);
        verify(workoutSessionRepository, never()).delete(any());
    }

    @Test
    void deleteThrowsWhenSessionIsMissing() {
        assertThatThrownBy(() -> service.delete(SESSION_ID)).isInstanceOf(ResourceNotFoundException.class);
        verify(workoutSessionRepository, never()).delete(any());
    }

    private void givenSessionExists() {
        when(workoutSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
    }

    private void givenSessionIdExists() {
        when(workoutSessionRepository.existsById(SESSION_ID)).thenReturn(true);
    }

    private void givenSessionCanBeLocked() {
        when(workoutSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
    }

    private void reserveSpots(int count) {
        for (int i = 0; i < count; i++) {
            session.reserveSpot();
        }
    }

    private Booking waitingBooking() {
        return new Booking(null, session, WAITLISTED, START.minusDays(1));
    }

    private void givenTrainerAndTypeExist() {
        when(trainerLockRepository.findByIdForUpdate(TRAINER_ID)).thenReturn(Optional.of(trainer));
        when(workoutTypeRepository.findById(TYPE_ID)).thenReturn(Optional.of(yoga));
    }

    private WorkoutSessionRequest request(LocalDateTime start, LocalDateTime end, int capacity) {
        return request("Morning Yoga", start, end, capacity);
    }

    private WorkoutSessionRequest request(String title, LocalDateTime start, LocalDateTime end, int capacity) {
        return new WorkoutSessionRequest(title, start, end, capacity, TRAINER_ID, TYPE_ID);
    }

    private void assertCreateFails(WorkoutSessionRequest request, Class<? extends Exception> type, String message) {
        assertThatThrownBy(() -> service.create(request)).isInstanceOf(type).hasMessageContaining(message);
        verify(workoutSessionRepository, never()).save(any());
    }

    private void assertUpdateFails(WorkoutSessionRequest request, Class<? extends Exception> type, String message) {
        assertThatThrownBy(() -> service.update(SESSION_ID, request))
                .isInstanceOf(type).hasMessageContaining(message);
        verify(workoutSessionRepository, never()).save(any());
    }
}
