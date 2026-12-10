package com.gtmn_scheduler.gtmn_scheduler.config;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class WebConfigTest {

    @Test
    void refusesToStartWithoutAnApiKey() {
        assertThrows(IllegalStateException.class, () -> new WebConfig(""));
        assertThrows(IllegalStateException.class, () -> new WebConfig("   "));
        assertThrows(IllegalStateException.class, () -> new WebConfig(null));
        new WebConfig("some-key");
    }
}
