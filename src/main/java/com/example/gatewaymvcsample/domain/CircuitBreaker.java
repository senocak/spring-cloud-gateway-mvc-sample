package com.example.gatewaymvcsample.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CircuitBreaker {
    private String name;
    private String fallbackUri;
    private Set<String> statusCodes;
    private String routeId;
    //private boolean resumeWithoutError;
}
