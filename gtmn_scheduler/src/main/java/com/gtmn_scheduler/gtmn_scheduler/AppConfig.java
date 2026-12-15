package com.gtmn_scheduler.gtmn_scheduler;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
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
    public Calendar calendar(Clock clock, @Value("${gtmn.timezone}") String timezone,
                             JdbcTemplate jdbc, TransactionTemplate transactions) {
        return new Calendar(clock, ZoneId.of(timezone), new StateStore(jdbc, transactions));
    }
}
