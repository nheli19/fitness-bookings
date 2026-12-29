package com.fitness.bookings.repository;

import com.fitness.bookings.entity.Trainer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TrainerLockRepository extends Repository<Trainer, Long> {

    // The row stays locked until the surrounding transaction ends.
    // Lock order: Trainer -> Member -> WorkoutSession. Never lock a trainer after a workout session.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trainer t where t.id = :id")
    Optional<Trainer> findByIdForUpdate(@Param("id") Long id);
}
