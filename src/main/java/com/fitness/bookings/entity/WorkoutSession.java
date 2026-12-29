package com.fitness.bookings.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "workout_sessions")
public class WorkoutSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(name = "max_capacity", nullable = false)
    private int maxCapacity;

    @Column(name = "booked_count", nullable = false)
    private int bookedCount = 0;

    @Version
    @Column(nullable = false)
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trainer_id", nullable = false)
    private Trainer trainer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_type_id", nullable = false)
    private WorkoutType workoutType;

    public WorkoutSession() {
    }

    public WorkoutSession(
            String title,
            LocalDateTime startTime,
            LocalDateTime endTime,
            int maxCapacity,
            Trainer trainer,
            WorkoutType workoutType
    ) {
        this.title = title;
        this.startTime = startTime;
        this.endTime = endTime;
        this.maxCapacity = maxCapacity;
        this.trainer = trainer;
        this.workoutType = workoutType;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public int getMaxCapacity() {
        return maxCapacity;
    }

    public void setMaxCapacity(int maxCapacity) {
        if (maxCapacity < bookedCount) {
            throw new IllegalStateException("Max capacity cannot be less than the booked count");
        }
        this.maxCapacity = maxCapacity;
    }

    public int getBookedCount() {
        return bookedCount;
    }

    public boolean hasFreeSpot() {
        return bookedCount < maxCapacity;
    }

    // Call only while the session row is locked with findByIdForUpdate.
    public void reserveSpot() {
        if (!hasFreeSpot()) {
            throw new IllegalStateException("Workout session has no free spots");
        }
        bookedCount++;
    }

    // Call only while the session row is locked with findByIdForUpdate.
    public void releaseSpot() {
        if (bookedCount == 0) {
            throw new IllegalStateException("Workout session has no reserved spots");
        }
        bookedCount--;
    }

    public Long getVersion() {
        return version;
    }

    public Trainer getTrainer() {
        return trainer;
    }

    public void setTrainer(Trainer trainer) {
        this.trainer = trainer;
    }

    public WorkoutType getWorkoutType() {
        return workoutType;
    }

    public void setWorkoutType(WorkoutType workoutType) {
        this.workoutType = workoutType;
    }
}
