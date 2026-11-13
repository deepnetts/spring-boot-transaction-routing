package com.example.routing.minimal.web;

import com.example.routing.minimal.domain.Payment;
import com.example.routing.minimal.domain.RoutingRecommendation;
import com.example.routing.minimal.ml.RoutingModel;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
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
    public RoutingRecommendation recommend(@Valid @RequestBody Payment payment) {
        return model.recommend(payment);
    }

    /** Tells the caller which fields are invalid, for example "amount: must be greater than 0". */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidPayment(MethodArgumentNotValidException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid payment");
        problem.setProperty("errors", e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .toList());
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadablePayment(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "The request body is not valid JSON, or a field is missing or has the wrong type");
    }
}
