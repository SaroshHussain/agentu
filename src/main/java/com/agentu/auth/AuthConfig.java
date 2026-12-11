package com.agentu.auth;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Supplies the clock used by bearer sessions so tests can freeze time. */
@Configuration
class AuthConfig {

    @Bean
    Clock authClock() {
        return Clock.systemUTC();
    }
}
