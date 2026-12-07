package com.promox.core.infrastructure.migration;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * With the {@code migrate} profile, the application applies the Flyway migrations and exits: the one-off task the
 * deployment runs before it updates the service (application-migrate.yaml turns Flyway on and the web server off).
 *
 * <p>Flyway migrates while the context starts, so this runner is reached only once they succeeded; a failed
 * migration fails the startup and the process exits with a non-zero code. The exit is explicit because the
 * application wouldn't stop by itself after startup.
 */
@Component
@Profile("migrate")
class MigrateAndExitRunner implements ApplicationRunner {

    private final ConfigurableApplicationContext context;

    MigrateAndExitRunner(ConfigurableApplicationContext context) {
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        System.exit(SpringApplication.exit(context));
    }
}
