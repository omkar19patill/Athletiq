package com.sportsphere;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.*;

class SportSphereApplicationTest {

    @Test
    void usesIndiaTimeEvenOnAUtcServer() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            SportSphereApplication.useVenueTimeZone();

            assertEquals(ZoneId.of("Asia/Kolkata"), ZoneId.systemDefault());
            Duration ahead = Duration.between(LocalDateTime.now(ZoneOffset.UTC), LocalDateTime.now());
            assertEquals(330, Math.round(ahead.toSeconds() / 60.0), "India is 5h30m ahead of UTC");
        } finally {
            TimeZone.setDefault(original);
        }
    }
}
