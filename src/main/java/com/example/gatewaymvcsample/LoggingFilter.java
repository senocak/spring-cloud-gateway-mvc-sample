package com.example.gatewaymvcsample;

import jakarta.annotation.Nonnull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;

@Component
public class LoggingFilter extends OncePerRequestFilter implements Ordered {
    private static final Logger log = LoggerFactory.getLogger(LoggingFilter.class);

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    protected void doFilterInternal(final @Nonnull HttpServletRequest request, final @Nonnull HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        final ContentCachingRequestWrapper wrappedRequest = new ContentCachingRequestWrapper(request);
        final ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
        logRequest(wrappedRequest);
        filterChain.doFilter(wrappedRequest, wrappedResponse);
        logResponse(wrappedResponse);
        wrappedResponse.copyBodyToResponse(); // important!
    }

    private void logRequest(final @Nonnull ContentCachingRequestWrapper request) throws IOException {
        final String requestBody = new String(request.getContentAsByteArray(), request.getCharacterEncoding());
        log.info("Incoming request: {} {} - body: {}", request.getMethod(), request.getRequestURI(), requestBody);
    }

    private void logResponse(final @Nonnull ContentCachingResponseWrapper response) throws IOException {
        final String responseBody = new String(response.getContentAsByteArray(), response.getCharacterEncoding());
        log.info("Outgoing response: status={} - body: {}", response.getStatus(), responseBody);
    }
}