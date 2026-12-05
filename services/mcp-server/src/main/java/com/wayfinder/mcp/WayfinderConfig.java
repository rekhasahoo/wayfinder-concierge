package com.wayfinder.mcp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class WayfinderConfig {

    @Bean
    public DbLocation dbLocation(@Value("${wayfinder.db-path}") String path) {
        Path db = Path.of(path).toAbsolutePath().normalize();
        if (!Files.exists(db)) {
            throw new IllegalStateException("Database not found at " + db
                    + ". Run the seeder first, or set WAYFINDER_DB.");
        }
        return new DbLocation(db);
    }
}