package com.fitness.bookings.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MemberRequest(
        @NotBlank(message = "First name is required") @Size(max = 100)
        String firstName,

        @NotBlank(message = "Last name is required") @Size(max = 100)
        String lastName,

        @NotBlank(message = "Email is required") @Email @Size(max = 150)
        String email,

        @Size(max = 30)
        String phone
) {
}
