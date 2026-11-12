package com.example.routing.web;

import com.example.routing.service.NoEligibleRouteException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Error responses in the RFC 9457 problem details format. The base class handles the standard
 * Spring MVC errors; this class adds the routing error and says which request fields are invalid.
 */
@RestControllerAdvice
public class RoutingExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NoEligibleRouteException.class)
    ProblemDetail noEligibleRoute(NoEligibleRouteException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("No eligible route");
        problem.setProperty("excluded", e.excluded());
        return problem;
    }

    /** Adds an {@code errors} list such as "currency: must match \"[A-Z]{3}\"" to the 400 response. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = e.getBody();
        problem.setProperty("errors", e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .toList());
        return handleExceptionInternal(e, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status,
                "The request body is not valid JSON, or a field has an unknown value or the wrong type");
        return handleExceptionInternal(e, problem, headers, status, request);
    }
}
