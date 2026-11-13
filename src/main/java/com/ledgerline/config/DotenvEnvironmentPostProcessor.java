package com.ledgerline.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads key-value pairs from a local .env file into the Spring Environment
 * if present in the working directory.
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final Logger log = LoggerFactory.getLogger(DotenvEnvironmentPostProcessor.class);
    private static final String PROPERTY_SOURCE_NAME = "dotenvProperties";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        loadDotenvIfPresent(environment);
        configureCloudRedisIfPresent(environment);
    }

    private void loadDotenvIfPresent(ConfigurableEnvironment environment) {
        File envFile = new File(".env");
        if (!envFile.exists() || !envFile.isFile()) {
            return;
        }

        Map<String, Object> envProperties = new HashMap<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(envFile, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                int eqIdx = line.indexOf('=');
                if (eqIdx <= 0) {
                    continue;
                }

                String key = line.substring(0, eqIdx).trim();
                String value = line.substring(eqIdx + 1).trim();

                // Strip optional surrounding quotes
                if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                    if (value.length() >= 2) {
                        value = value.substring(1, value.length() - 1);
                    }
                }

                envProperties.put(key, value);
            }

            if (!envProperties.isEmpty()) {
                // Add with lower precedence than system env, but higher than application.yml defaults
                environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, envProperties));
                log.info("Loaded {} configuration properties from local .env file", envProperties.size());
            }
        } catch (IOException e) {
            log.warn("Failed to read local .env file: {}", e.getMessage());
        }
    }

    private void configureCloudRedisIfPresent(ConfigurableEnvironment environment) {
        String redisUrl = environment.getProperty("REDIS_URL");
        if (redisUrl == null || redisUrl.isBlank()) {
            return;
        }

        try {
            java.net.URI uri = java.net.URI.create(redisUrl);
            Map<String, Object> redisProps = new HashMap<>();
            redisProps.put("spring.data.redis.url", redisUrl);

            if ("rediss".equalsIgnoreCase(uri.getScheme())) {
                redisProps.put("spring.data.redis.ssl.enabled", "true");
            }

            if (uri.getHost() != null) {
                redisProps.put("spring.data.redis.host", uri.getHost());
            }

            if (uri.getPort() != -1) {
                redisProps.put("spring.data.redis.port", String.valueOf(uri.getPort()));
            }

            if (uri.getUserInfo() != null) {
                String userInfo = uri.getUserInfo();
                int colonIdx = userInfo.indexOf(':');
                String password = colonIdx >= 0 ? userInfo.substring(colonIdx + 1) : userInfo;
                redisProps.put("spring.data.redis.password", password);
            }

            environment.getPropertySources().addFirst(new MapPropertySource("cloudRedisProperties", redisProps));
            log.info("Configured Cloud Redis connection from REDIS_URL ({}:{}, ssl={})",
                    uri.getHost(), uri.getPort() != -1 ? uri.getPort() : 6379, "rediss".equalsIgnoreCase(uri.getScheme()));
        } catch (Exception e) {
            log.warn("Failed to parse REDIS_URL [{}]: {}", redisUrl, e.getMessage());
        }
    }
}

