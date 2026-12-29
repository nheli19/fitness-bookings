package com.fitness.bookings.controller;

import com.fitness.bookings.dto.BookingCancellationResponse;
import com.fitness.bookings.dto.BookingResponse;
import com.fitness.bookings.entity.BookingStatus;
import com.fitness.bookings.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a booking and promote the first waiting member when a seat opens")
    public BookingCancellationResponse cancel(@PathVariable Long id) {
        return bookingService.cancel(id);
    }
}
