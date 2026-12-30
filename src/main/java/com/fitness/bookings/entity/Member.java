package com.fitness.bookings.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "members")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(name = "total_penalty_fees", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalPenaltyFees = BigDecimal.ZERO;

    public Member() {
    }

    public Member(String firstName, String lastName, String email, String phone) {
        update(firstName, lastName, email, phone);
    }

    public void update(String firstName, String lastName, String email, String phone) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
    }

    public Long getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public BigDecimal getTotalPenaltyFees() {
        return totalPenaltyFees;
    }

    public void addPenaltyFee(BigDecimal fee) {
        totalPenaltyFees = totalPenaltyFees.add(fee);
    }
}
