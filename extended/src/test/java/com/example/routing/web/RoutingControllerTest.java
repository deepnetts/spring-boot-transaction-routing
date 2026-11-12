package com.example.routing.web;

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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "routing.model.training-samples=3000",
        "routing.model.test-samples=1000",
        "routing.model.max-epochs=10",
        // accept every candidate here; the quality gate itself is tested in RoutingModelServiceTest
        "routing.model.quality-tolerance=1.0"})
@AutoConfigureMockMvc
class RoutingControllerTest {

    private static final String VISA_PAYMENT = """
            {"amount": 100.00, "currency": "USD", "cardBrand": "VISA", "cardType": "CREDIT",
             "issuerCountry": "US", "merchantCountry": "US", "mcc": "5411", "channel": "ECOMMERCE",
             "threeDsAuthenticated": true, "customerRiskScore": 0.1}""";

    @TempDir
    static Path modelDir;

    @DynamicPropertySource
    static void modelFile(DynamicPropertyRegistry registry) {
        registry.add("routing.model.path", () -> modelDir.resolve("routing-model.dnet").toString());
    }

    @Autowired
    MockMvc mockMvc;

    @Test
    void decisionIsMadeByTheModelAndCounted() throws Exception {
        mockMvc.perform(post("/api/routing/decisions").contentType(MediaType.APPLICATION_JSON).content(VISA_PAYMENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("MODEL"))
                .andExpect(jsonPath("$.route").isString())
                .andExpect(jsonPath("$.excluded[*].route").value(hasItem("AMEX_DIRECT")));

        mockMvc.perform(get("/actuator/metrics/routing.decisions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").isNumber());
    }

    @Test
    void transactionNoRouteCanProcessReturns422() throws Exception {
        mockMvc.perform(post("/api/routing/decisions").contentType(MediaType.APPLICATION_JSON).content("""
                        {"amount": 150000, "currency": "USD", "cardBrand": "AMEX", "cardType": "CREDIT",
                         "issuerCountry": "US", "merchantCountry": "US", "mcc": "5411", "channel": "POS"}"""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.excluded").isArray());
    }

    @Test
    void invalidTransactionReturns400() throws Exception {
        mockMvc.perform(post("/api/routing/decisions").contentType(MediaType.APPLICATION_JSON)
                        .content(VISA_PAYMENT.replace("\"USD\"", "\"usd\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0]").value(startsWith("currency:")));
    }

    @Test
    void modelInfoReportsBusinessValueAndHealthReportsTheModel() throws Exception {
        mockMvc.perform(get("/api/routing/model"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.businessValue.model.netAmount").isNumber())
                .andExpect(jsonPath("$.metrics.businessValue.labelStrategy.netAmount").isNumber())
                .andExpect(jsonPath("$.metrics.businessValue.revenueOptimum.netAmount").isNumber());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.routingModel.status").value("UP"))
                .andExpect(jsonPath("$.components.routingModel.details.version").isString());
    }

    @Test
    void retrainingActivatesAPassingCandidate() throws Exception {
        mockMvc.perform(post("/api/routing/model/retrain"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.origin").value("TRAINED"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(jsonPath("$.components.routingModel.details.lastRetraining").isString());
    }
}
