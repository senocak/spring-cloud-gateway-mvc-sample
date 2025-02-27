package com.example.gatewaymvcsample.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ApiRoute {
    private String id;
    private String routeIdentifier;
    private String uri;
    private String method;
    private String path;
    private List<String> headers;
    private String host;
    private List<String> requestHeaders;
    private List<String> responseHeader;
    private Integer retry;
    private String rewritePath;
    private boolean requestRateLimiter;
    private Integer setStatus;
    private CircuitBreaker circuitBreaker;
}

