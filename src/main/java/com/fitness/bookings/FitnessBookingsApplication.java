package com.fitness.bookings;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

@SpringBootApplication
public class FitnessBookingsApplication {

	public static void main(String[] args) {
		SpringApplication.run(FitnessBookingsApplication.class, args);
	}

	@Bean
	Clock bookingClock() {
		return Clock.systemDefaultZone();
	}

}
