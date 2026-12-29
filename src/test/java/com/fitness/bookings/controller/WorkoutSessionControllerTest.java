package com.fitness.bookings.controller;

import com.fitness.bookings.dto.WorkoutSessionRequest;
import com.fitness.bookings.dto.WorkoutSessionResponse;
import com.fitness.bookings.entity.Trainer;
import com.fitness.bookings.entity.WorkoutSession;
import com.fitness.bookings.entity.WorkoutType;
import com.fitness.bookings.exception.BadRequestException;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.mapper.WorkoutSessionMapper;
import com.fitness.bookings.service.WorkoutSessionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WorkoutSessionController.class)
class WorkoutSessionControllerTest {

    private static final String URL = "/api/workout-sessions";
    private static final LocalDateTime START = LocalDateTime.of(2099, 1, 15, 10, 0);
    private static final LocalDateTime END = LocalDateTime.of(2099, 1, 15, 11, 0);
    private static final WorkoutSessionRequest REQUEST =
            new WorkoutSessionRequest("Morning Yoga", START, END, 10, 2L, 3L);
    private static final WorkoutSessionResponse RESPONSE =
            new WorkoutSessionResponse(1L, "Morning Yoga", START, END, 10, 4, 2L, "Ana Ivanova", 3L, "Yoga");
    private static final String VALID_JSON = json("Morning Yoga", "2099-01-15T10:00:00", 10);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkoutSessionService workoutSessionService;

    @Test
    void getAllReturnsSessions() throws Exception {
        when(workoutSessionService.getAll()).thenReturn(List.of(RESPONSE));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void getByIdReturnsSession() throws Exception {
        when(workoutSessionService.getById(1L)).thenReturn(RESPONSE);

        mockMvc.perform(get(URL + "/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(10)))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.title").value("Morning Yoga"))
                .andExpect(jsonPath("$.startTime").value("2099-01-15T10:00:00"))
                .andExpect(jsonPath("$.endTime").value("2099-01-15T11:00:00"))
                .andExpect(jsonPath("$.maxCapacity").value(10))
                .andExpect(jsonPath("$.bookedCount").value(4))
                .andExpect(jsonPath("$.trainerId").value(2))
                .andExpect(jsonPath("$.trainerName").value("Ana Ivanova"))
                .andExpect(jsonPath("$.workoutTypeId").value(3))
                .andExpect(jsonPath("$.workoutTypeName").value("Yoga"));
    }

    @Test
    void createReturnsCreated() throws Exception {
        when(workoutSessionService.create(REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void updateReturnsOk() throws Exception {
        when(workoutSessionService.update(1L, REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete(URL + "/1"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(workoutSessionService).delete(1L);
    }

    @Test
    void createIgnoresBookedCountAndVersionFromClient() throws Exception {
        when(workoutSessionService.create(any())).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(jsonWithServerManagedFields()))
                .andExpect(status().isCreated());

        ArgumentCaptor<WorkoutSessionRequest> captor = ArgumentCaptor.forClass(WorkoutSessionRequest.class);
        verify(workoutSessionService).create(captor.capture());
        assertServerManagedFieldsAreIgnored(captor.getValue());
    }

    @Test
    void updateIgnoresBookedCountAndVersionFromClient() throws Exception {
        when(workoutSessionService.update(eq(1L), any())).thenReturn(RESPONSE);

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(jsonWithServerManagedFields()))
                .andExpect(status().isOk());

        ArgumentCaptor<WorkoutSessionRequest> captor = ArgumentCaptor.forClass(WorkoutSessionRequest.class);
        verify(workoutSessionService).update(eq(1L), captor.capture());
        assertServerManagedFieldsAreIgnored(captor.getValue());
    }

    @Test
    void createReturnsBadRequestWhenAllFieldsAreMissing() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors", aMapWithSize(6)))
                .andExpect(jsonPath("$.validationErrors.title").value("Title is required"))
                .andExpect(jsonPath("$.validationErrors.startTime").value("Start time is required"))
                .andExpect(jsonPath("$.validationErrors.endTime").value("End time is required"))
                .andExpect(jsonPath("$.validationErrors.maxCapacity").value("Max capacity is required"))
                .andExpect(jsonPath("$.validationErrors.trainerId").value("Trainer ID is required"))
                .andExpect(jsonPath("$.validationErrors.workoutTypeId").value("Workout type ID is required"));

        verifyNoInteractions(workoutSessionService);
    }

    @Test
    void createReturnsBadRequestWhenValuesAreInvalid() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content(json("x".repeat(101), "2020-01-15T10:00:00", 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors", aMapWithSize(3)))
                .andExpect(jsonPath("$.validationErrors.title").value("Title must be at most 100 characters"))
                .andExpect(jsonPath("$.validationErrors.startTime").value("Start time must be in the future"))
                .andExpect(jsonPath("$.validationErrors.maxCapacity").value("Max capacity must be at least 1"));

        verifyNoInteractions(workoutSessionService);
    }

    @Test
    void updateReturnsBadRequestWhenBodyIsInvalid() throws Exception {
        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON)
                        .content(json("  ", "2099-01-15T10:00:00", 10)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.title").value("Title is required"));

        verifyNoInteractions(workoutSessionService);
    }

    @Test
    void createReturnsBadRequestWhenServiceRejectsTimes() throws Exception {
        when(workoutSessionService.create(any()))
                .thenThrow(new BadRequestException("End time must be after start time"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("End time must be after start time"));
    }

    @Test
    void getByIdReturnsNotFound() throws Exception {
        when(workoutSessionService.getById(99L)).thenThrow(new ResourceNotFoundException("Workout session not found"));

        mockMvc.perform(get(URL + "/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Workout session not found"));
    }

    @Test
    void createReturnsNotFoundWhenTrainerIsMissing() throws Exception {
        when(workoutSessionService.create(any())).thenThrow(new ResourceNotFoundException("Trainer not found"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateReturnsNotFound() throws Exception {
        when(workoutSessionService.update(eq(99L), any()))
                .thenThrow(new ResourceNotFoundException("Workout session not found"));

        mockMvc.perform(put(URL + "/99").contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteReturnsNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Workout session not found")).when(workoutSessionService).delete(99L);

        mockMvc.perform(delete(URL + "/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createReturnsConflictWhenTrainerIsBusy() throws Exception {
        when(workoutSessionService.create(any())).thenThrow(new BusinessConflictException("Trainer is busy"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Trainer is busy"));
    }

    @Test
    void updateReturnsConflictOnConcurrentModification() throws Exception {
        when(workoutSessionService.update(eq(1L), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException("WorkoutSession", 1L));

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(VALID_JSON))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteReturnsConflictWhenSessionHasBookings() throws Exception {
        doThrow(new BusinessConflictException("Session has bookings")).when(workoutSessionService).delete(1L);

        mockMvc.perform(delete(URL + "/1"))
                .andExpect(status().isConflict());
    }

    private static String jsonWithServerManagedFields() {
        return VALID_JSON.replaceFirst("\\{", "{ \"bookedCount\": 7, \"version\": 42,");
    }

    private static void assertServerManagedFieldsAreIgnored(WorkoutSessionRequest received) {
        assertThat(received).isEqualTo(REQUEST);

        WorkoutSession session = new WorkoutSessionMapper().toEntity(received, new Trainer(), new WorkoutType());
        assertThat(session.getBookedCount()).isZero();
        assertThat(session.getVersion()).isNull();
    }

    private static String json(String title, String startTime, int maxCapacity) {
        return """
                {
                  "title": "%s",
                  "startTime": "%s",
                  "endTime": "2099-01-15T11:00:00",
                  "maxCapacity": %d,
                  "trainerId": 2,
                  "workoutTypeId": 3
                }
                """.formatted(title, startTime, maxCapacity);
    }
}
