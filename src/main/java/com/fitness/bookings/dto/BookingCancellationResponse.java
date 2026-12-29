package com.fitness.bookings.dto;

public record BookingCancellationResponse(BookingResponse booking, BookingResponse promotedBooking) {
}
