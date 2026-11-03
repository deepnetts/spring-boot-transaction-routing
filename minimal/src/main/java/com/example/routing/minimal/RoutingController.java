package com.example.routing.minimal;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RoutingController {

    private final RoutingModel model;

    public RoutingController(RoutingModel model) {
        this.model = model;
    }

    @PostMapping("/api/routing/recommendation")
    public RoutingRecommendation recommend(@Valid @RequestBody PaymentRequest payment) {
        return model.recommend(payment);
    }
}
