package com.example.fileshare.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Every class asks for a Clock instead of calling Instant.now().
 * In tests we swap in a clock we can move forward, so "expires in 1 hour" is tested in milliseconds.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}