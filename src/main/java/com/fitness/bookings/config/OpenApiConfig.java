package com.fitness.bookings.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI fitnessBookingsOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Fitness Studio Bookings API")
                        .description("REST API for managing trainers, specialties, group workout sessions, and bookings with waitlist and cancellation rules.")
                        .version("1.0"));
    }
}

