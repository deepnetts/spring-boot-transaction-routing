package com.example.routing.web;

import com.example.routing.service.NoEligibleRouteException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class RoutingExceptionHandler {

    @ExceptionHandler(NoEligibleRouteException.class)
    ProblemDetail noEligibleRoute(NoEligibleRouteException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("No eligible route");
        problem.setProperty("excluded", e.excluded());
        return problem;
    }
}
