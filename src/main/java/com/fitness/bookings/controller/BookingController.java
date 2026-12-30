package com.fitness.bookings.controller;

import com.fitness.bookings.dto.BookingCancellationResponse;
import com.fitness.bookings.dto.BookingRequest;
import com.fitness.bookings.dto.BookingResponse;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.exception.ApiErrorResponse;
import com.fitness.bookings.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
@Tag(name = "Bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping
    @Operation(summary = "List bookings, optionally filtered by workout session, member or status")
    public List<BookingResponse> search(@RequestParam(required = false) Long workoutSessionId,
                                        @RequestParam(required = false) Long memberId,
                                        @RequestParam(required = false) BookingStatus status) {
        return bookingService.search(workoutSessionId, memberId, status);
    }

    @GetMapping("/{id}")
    public BookingResponse getById(@PathVariable Long id) {
        return bookingService.getById(id);
    }

    @PostMapping
    @Operation(summary = "Book a workout session for a member",
            description = "The booking is CONFIRMED while there are free spots, otherwise it is WAITLISTED.")
    @ApiResponse(responseCode = "201", description = "Booking created with status CONFIRMED or WAITLISTED")
    @ApiResponse(responseCode = "400", description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Member or workout session not found",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    @ApiResponse(responseCode = "409",
            description = "The session has started, or the member has an active booking for it or at the same time",
            content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    public ResponseEntity<BookingResponse> create(@Valid @RequestBody BookingRequest request) {
        BookingResponse created = bookingService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a booking and promote the first waiting member when a seat opens",
            description = "A confirmed booking cancelled less than 24 hours before the workout incurs a late fee.")
    public BookingCancellationResponse cancel(@PathVariable Long id) {
        return bookingService.cancel(id);
    }
}
