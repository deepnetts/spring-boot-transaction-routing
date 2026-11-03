package com.example.routing.service;

import java.util.List;

public class NoEligibleRouteException extends RuntimeException {

    private final transient List<RoutingDecision.ExcludedRoute> excluded;

    public NoEligibleRouteException(List<RoutingDecision.ExcludedRoute> excluded) {
        super("No route can process this transaction");
        this.excluded = excluded;
    }

    public List<RoutingDecision.ExcludedRoute> excluded() {
        return excluded;
    }
}
