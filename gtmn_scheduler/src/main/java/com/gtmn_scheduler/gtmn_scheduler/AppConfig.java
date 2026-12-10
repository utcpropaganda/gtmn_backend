package com.gtmn_scheduler.gtmn_scheduler;

import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * creates utc clock and the calendar bean
 * AppConfig
 */

@Configuration
public class AppConfig {

    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    public Calendar calendar(Clock clock,
                             @Value("${gtmn.timezone:America/New_York}") String timezone,
                             @Value("${gtmn.state-file:}") String stateFile) {
        StateStore store = stateFile.isBlank() ? null : new StateStore(Path.of(stateFile), Calendar.ROOMS);
        return new Calendar(clock, ZoneId.of(timezone), store);
    }
}
