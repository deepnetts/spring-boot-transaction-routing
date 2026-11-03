package com.example.routing.minimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RoutingControllerTest {

    @TempDir
    static Path modelDir;

    @DynamicPropertySource
    static void modelFile(DynamicPropertyRegistry registry) {
        registry.add("routing.model-file", () -> modelDir.resolve("routing-model.dnet").toString());
    }

    @Autowired
    MockMvc mockMvc;

    @Test
    void safeDomesticDebitPaymentGoesToTheLocalBank() throws Exception {
        recommend("""
                {"amount": 80, "crossBorder": false, "online": false, "debitCard": true, "riskScore": 0.05}""",
                "LOCAL_BANK");
    }

    @Test
    void foreignCardGoesToTheGlobalProcessor() throws Exception {
        recommend("""
                {"amount": 120, "crossBorder": true, "online": true, "debitCard": false, "riskScore": 0.05}""",
                "GLOBAL_PROCESSOR");
    }

    @Test
    void riskyPaymentGoesToTheRiskSpecialist() throws Exception {
        recommend("""
                {"amount": 60, "crossBorder": false, "online": true, "debitCard": false, "riskScore": 0.7}""",
                "RISK_SPECIALIST");
    }

    @Test
    void invalidPaymentIsRejected() throws Exception {
        mockMvc.perform(post("/api/routing/recommendation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": -5, "crossBorder": false, "online": true, "debitCard": false, "riskScore": 3}"""))
                .andExpect(status().isBadRequest());
    }

    private void recommend(String payment, String expectedProcessor) throws Exception {
        mockMvc.perform(post("/api/routing/recommendation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payment))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processor").value(expectedProcessor))
                .andExpect(jsonPath("$.baselineProcessor").value("LOCAL_BANK"))
                .andExpect(jsonPath("$.modelScores.LOCAL_BANK").isNumber());
    }
}
