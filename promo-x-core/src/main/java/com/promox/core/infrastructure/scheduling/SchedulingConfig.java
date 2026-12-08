package com.promox.core.infrastructure.scheduling;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Off with the {@code migrate} profile, so no scheduled job runs while the migration task applies the migrations. */
@Configuration
@EnableScheduling
@Profile("!migrate")
public class SchedulingConfig {
}
