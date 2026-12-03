package com.medichannel.backend.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the clock used for booking cutoffs. All clinic times use the
 * Asia/Colombo timezone (BR-11).
 */
@Configuration
public class ClinicClockConfiguration {

    public static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Colombo");

    @Bean
    public Clock clinicClock() {
        return Clock.system(CLINIC_ZONE);
    }
}
