package com.gtmn_scheduler.gtmn_scheduler;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class ClockTestConfig {
    @Bean
    @Primary
    public MutableClock testClock() {
        return MutableClock.atLocal(MutableClock.WEEK_START);
    }
}
