package com.ledgerline.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.StandardEnvironment;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class DotenvEnvironmentPostProcessorTest {

    @Test
    void postProcessEnvironment_loadsDotenvVariables() throws IOException {
        File envFile = new File(".env");
        boolean existedBefore = envFile.exists();

        if (!existedBefore) {
            try (FileWriter writer = new FileWriter(envFile)) {
                writer.write("TEST_DOTENV_KEY=test_value\n");
            }
        }

        try {
            DotenvEnvironmentPostProcessor processor = new DotenvEnvironmentPostProcessor();
            ConfigurableEnvironment environment = new StandardEnvironment();
            processor.postProcessEnvironment(environment, new SpringApplication());

            assertNotNull(environment.getProperty("DB_URL"), "DB_URL from .env should be present");
        } finally {
            if (!existedBefore && envFile.exists()) {
                envFile.delete();
            }
        }
    }
}

