package com.fitness.bookings.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "bookings", indexes = {
        @Index(name = "idx_bookings_session_status_id", columnList = "workout_session_id, status, id"),
        @Index(name = "idx_bookings_member_status", columnList = "member_id, status")
})
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_session_id", nullable = false)
    private WorkoutSession workoutSession;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BookingStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "penalty_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal penaltyFee = BigDecimal.ZERO;

    protected Booking() {
    }

    public Booking(Member member, WorkoutSession workoutSession, BookingStatus status, LocalDateTime createdAt) {
        this.member = member;
        this.workoutSession = workoutSession;
        this.status = status;
        this.createdAt = createdAt;
    }

    public void cancel(LocalDateTime cancelledAt) {
        this.cancelledAt = cancelledAt;
        status = BookingStatus.CANCELLED;
    }

    public void cancelLate(LocalDateTime cancelledAt, BigDecimal fee) {
        this.cancelledAt = cancelledAt;
        this.penaltyFee = fee;
        status = BookingStatus.LATE_CANCELLED;
    }

    public void confirm() {
        status = BookingStatus.CONFIRMED;
    }

    public Long getId() {
        return id;
    }

    public Member getMember() {
        return member;
    }

    public WorkoutSession getWorkoutSession() {
        return workoutSession;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public BigDecimal getPenaltyFee() {
        return penaltyFee;
    }
}
