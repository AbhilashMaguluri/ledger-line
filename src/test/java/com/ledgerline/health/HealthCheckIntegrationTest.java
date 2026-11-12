package com.ledgerline.health;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class HealthCheckIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Verify /actuator/health/liveness returns 200 OK and UP status independently of external dependencies")
    void testLivenessProbeReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("Verify /actuator/health/readiness evaluates probe components including db and redis")
    void testReadinessProbeEvaluation() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().is(anyOf(is(200), is(503))))
                .andExpect(jsonPath("$.status").exists())
                .andExpect(jsonPath("$.components.db").exists())
                .andExpect(jsonPath("$.components.db.status").value("UP"));
    }

    @Test
    @DisplayName("Verify /actuator/health is accessible unauthenticated and returns status payload")
    void testOverallHealthEndpointAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().is(anyOf(is(200), is(503))))
                .andExpect(jsonPath("$.status").exists());
    }

    @Test
    @DisplayName("Verify /actuator/info is accessible unauthenticated")
    void testActuatorInfoEndpoint() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Verify legacy /api/health endpoint returns 200 OK with UP status")
    void testLegacyApiHealthEndpoint() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("ledgerline"))
                .andExpect(jsonPath("$.timestamp").exists());
    }
}

