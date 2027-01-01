package com.sportsphere;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class SportSphereApplication {
    public static void main(String[] args) {
        useVenueTimeZone();
        SpringApplication.run(SportSphereApplication.class, args);
    }

    /** All venues are in India, but cloud servers run in UTC. Slot, refund and "already started" checks use local time. */
    static void useVenueTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
    }
}
