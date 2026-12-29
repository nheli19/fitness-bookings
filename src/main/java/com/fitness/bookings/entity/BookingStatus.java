package com.fitness.bookings.entity;

public enum BookingStatus {
    CONFIRMED,
    WAITLISTED,
    CANCELLED,
    LATE_CANCELLED;

    public boolean isCancelled() {
        return this == CANCELLED || this == LATE_CANCELLED;
    }
}
