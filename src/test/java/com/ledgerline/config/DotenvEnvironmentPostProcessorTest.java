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

    @Test
    void postProcessEnvironment_parsesRedissUrl() {
        DotenvEnvironmentPostProcessor processor = new DotenvEnvironmentPostProcessor();
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getSystemProperties().put("REDIS_URL", "rediss://default:upstashSecretPass123@us1-quick-koala-12345.upstash.io:6379");

        try {
            processor.postProcessEnvironment(environment, new SpringApplication());

            assertEquals("us1-quick-koala-12345.upstash.io", environment.getProperty("spring.data.redis.host"));
            assertEquals("6379", environment.getProperty("spring.data.redis.port"));
            assertEquals("upstashSecretPass123", environment.getProperty("spring.data.redis.password"));
            assertEquals("true", environment.getProperty("spring.data.redis.ssl.enabled"));
        } finally {
            environment.getSystemProperties().remove("REDIS_URL");
        }
    }
}

