package com.fitness.bookings.dto;

import com.fitness.bookings.entity.BookingStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BookingResponse(
        Long id,
        Long memberId,
        Long workoutSessionId,
        BookingStatus status,
        LocalDateTime createdAt,
        LocalDateTime cancelledAt,
        BigDecimal penaltyFee
) {
}
