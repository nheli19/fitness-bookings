package com.fitness.bookings.dto;

import java.math.BigDecimal;

public record MemberResponse(
        Long id,
        String firstName,
        String lastName,
        String email,
        String phone,
        BigDecimal totalPenaltyFees
) {
}
