package com.fitness.bookings.mapper;

import com.fitness.bookings.dto.BookingResponse;
import com.fitness.bookings.entity.Booking;
import org.springframework.stereotype.Component;

@Component
public class BookingMapper {

    public BookingResponse toResponse(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getMember().getId(), booking.getWorkoutSession().getId(),
                booking.getStatus(), booking.getCreatedAt(), booking.getCancelledAt(), booking.getPenaltyFee());
    }
}
