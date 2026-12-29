package com.fitness.bookings.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkoutSessionTest {

    private static final LocalDateTime START = LocalDateTime.of(2099, 1, 15, 10, 0);

    private final WorkoutSession session = new WorkoutSession("Yoga", START, START.plusHours(1), 2, null, null);

    @Test
    void newSessionHasNoReservedSpots() {
        assertThat(session.getBookedCount()).isZero();
        assertThat(session.hasFreeSpot()).isTrue();
    }

    @Test
    void reserveSpotFillsSessionUpToMaxCapacity() {
        session.reserveSpot();
        assertThat(session.getBookedCount()).isEqualTo(1);
        assertThat(session.hasFreeSpot()).isTrue();

        session.reserveSpot();
        assertThat(session.getBookedCount()).isEqualTo(2);
        assertThat(session.hasFreeSpot()).isFalse();
    }

    @Test
    void reserveSpotThrowsWhenSessionIsFull() {
        session.reserveSpot();
        session.reserveSpot();

        assertThatThrownBy(session::reserveSpot).isInstanceOf(IllegalStateException.class);
        assertThat(session.getBookedCount()).isEqualTo(2);
    }

    @Test
    void releaseSpotMakesSpotAvailableAgain() {
        session.reserveSpot();
        session.reserveSpot();

        session.releaseSpot();

        assertThat(session.getBookedCount()).isEqualTo(1);
        assertThat(session.hasFreeSpot()).isTrue();
    }

    @Test
    void releaseSpotThrowsWhenNothingIsReserved() {
        assertThatThrownBy(session::releaseSpot).isInstanceOf(IllegalStateException.class);
        assertThat(session.getBookedCount()).isZero();
    }

    @Test
    void maxCapacityCanBeReducedOnlyToBookedCount() {
        session.reserveSpot();

        session.setMaxCapacity(1);
        assertThat(session.hasFreeSpot()).isFalse();

        assertThatThrownBy(() -> session.setMaxCapacity(0)).isInstanceOf(IllegalStateException.class);
        assertThat(session.getMaxCapacity()).isEqualTo(1);
    }
}
