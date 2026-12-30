package com.fitness.bookings.controller;

import com.fitness.bookings.dto.BookingRequest;
import com.fitness.bookings.dto.BookingResponse;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.exception.BusinessConflictException;
import com.fitness.bookings.exception.ResourceNotFoundException;
import com.fitness.bookings.service.BookingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
class BookingControllerTest {

    private static final BookingRequest REQUEST = new BookingRequest(1L, 2L);
    private static final String VALID_JSON = "{\"memberId\":1,\"workoutSessionId\":2}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

    @ParameterizedTest
    @EnumSource(value = BookingStatus.class, names = {"CONFIRMED", "WAITLISTED"})
    void createReturns201ForConfirmedAndWaitlistedBookings(BookingStatus bookingStatus) throws Exception {
        when(bookingService.create(REQUEST)).thenReturn(new BookingResponse(
                5L, 1L, 2L, bookingStatus, LocalDateTime.of(2099, 1, 10, 9, 0), null, BigDecimal.ZERO));

        sendCreate(VALID_JSON)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.memberId").value(1))
                .andExpect(jsonPath("$.workoutSessionId").value(2))
                .andExpect(jsonPath("$.status").value(bookingStatus.name()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"memberId\":null,\"workoutSessionId\":null}",
            "{\"memberId\":0,\"workoutSessionId\":-1}"
    })
    void createReturns400ForMissingOrNonPositiveIds(String json) throws Exception {
        sendCreate(json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.validationErrors.memberId").exists())
                .andExpect(jsonPath("$.validationErrors.workoutSessionId").exists());
        verifyNoInteractions(bookingService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"memberId\":1,",
            "{\"memberId\":\"invalid\",\"workoutSessionId\":2}",
            ""
    })
    void createReturns400ForUnreadableRequestBody(String json) throws Exception {
        sendCreate(json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Request body is missing or invalid"));
        verifyNoInteractions(bookingService);
    }

    @Test
    void createReturns404WhenMemberOrSessionIsMissing() throws Exception {
        when(bookingService.create(REQUEST)).thenThrow(new ResourceNotFoundException("Member not found with id: 1"));

        sendCreate(VALID_JSON)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Member not found with id: 1"));
    }

    @Test
    void createReturns409WhenBusinessRuleIsBroken() throws Exception {
        when(bookingService.create(REQUEST)).thenThrow(new BusinessConflictException("Already booked"));

        sendCreate(VALID_JSON)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Already booked"));
    }

    private ResultActions sendCreate(String json) throws Exception {
        return mockMvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
