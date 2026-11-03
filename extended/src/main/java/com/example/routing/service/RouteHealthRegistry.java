package com.example.routing.service;

import com.example.routing.domain.Route;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which routes are currently up. In production this would be fed by processor
 * health checks or a circuit breaker; here it is toggled through the API.
 */
@Component
public class RouteHealthRegistry {

    private final Map<Route, Boolean> available = new ConcurrentHashMap<>();

    public boolean isAvailable(Route route) {
        return available.getOrDefault(route, true);
    }

    public void setAvailable(Route route, boolean isAvailable) {
        available.put(route, isAvailable);
    }
}
