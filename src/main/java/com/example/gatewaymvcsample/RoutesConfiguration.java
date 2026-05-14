package com.example.gatewaymvcsample;

import com.example.gatewaymvcsample.domain.ApiRoute;
import com.example.gatewaymvcsample.domain.CircuitBreaker;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.AsyncProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.cloud.gateway.server.mvc.filter.CircuitBreakerFilterFunctions;
import org.springframework.cloud.gateway.server.mvc.filter.RetryFilterFunctions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static java.time.Duration.ofSeconds;
import static org.springframework.cloud.gateway.server.mvc.filter.AfterFilterFunctions.setStatus;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.adaptCachedBody;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.addRequestHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.fallbackHeaders;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.rewritePath;
import static org.springframework.cloud.gateway.server.mvc.filter.Bucket4jFilterFunctions.rateLimit;
import static org.springframework.cloud.gateway.server.mvc.filter.CircuitBreakerFilterFunctions.circuitBreaker;
import static org.springframework.cloud.gateway.server.mvc.filter.FilterFunctions.addResponseHeader;
import static org.springframework.cloud.gateway.server.mvc.filter.RetryFilterFunctions.retry;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.header;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.host;
import static org.springframework.web.servlet.function.RequestPredicates.method;
import static org.springframework.web.servlet.function.RequestPredicates.path;

@Configuration(proxyBeanMethods = false)
public class RoutesConfiguration {
    private final RedisProperties redisProperties;
    private final CircuitBreaker circuitBreaker1 = CircuitBreaker.builder()
            .name("myCircuitBreaker")
            .fallbackUri("/fallback")
            .statusCodes(Set.of("400", "INTERNAL_SERVER_ERROR"))
            .routeId("routeId")
            .build();
    private final ApiRoute apiRouteCreateUser = ApiRoute.builder()
            .routeIdentifier("routeId1")
            .uri("http://localhost:4000")
            //.method("POST") // means all methods
            .path("/json/**")
            .headers(List.of("anil:regex=se.*ak"))
            .host("api.turkcell.com.tr")
            .requestHeaders(List.of("key:value"))
            .responseHeader(List.of("response1:response2"))
            .retry(4)
            .rewritePath("/json(?<segment>.*):/${segment}")
            .requestRateLimiter(true)
            //.setStatus(210)
            .circuitBreaker(circuitBreaker1)
            .build();
    private final List<ApiRoute> apiRouteList = List.of(apiRouteCreateUser);

    public RoutesConfiguration(final RedisProperties redisProperties) {
        this.redisProperties = redisProperties;
    }

    @Bean
    public RouterFunction<ServerResponse> routerFunction() {
        RouterFunctions.Builder route = RouterFunctions.route();
        for (ApiRoute apiRoute : apiRouteList) {
            RequestPredicate path = path(apiRoute.getPath());
            if (apiRoute.getMethod() != null)
                path = path.and(method(HttpMethod.valueOf(apiRoute.getMethod())));
            if (apiRoute.getHeaders() != null) {
                for (String header : apiRoute.getHeaders()) {
                    final String[] parts = header.split(":", 2);
                    String key = parts[0];
                    String value = parts[1];
                    RequestPredicate _header = null;
                    if (value == null)
                        _header = header(key);
                    else if (value.startsWith("regex="))
                        _header = header(key, value.substring(6));
                    if (_header != null)
                        path = path.and(_header);
                }
            }
            if (apiRoute.getHost() != null)
                path = path.and(host(apiRoute.getHost()));
            route = route.before(adaptCachedBody());
            route = route.route(path, http(apiRoute.getUri()));
            //route = route.route(path, http()).before(uri(apiRoute.getUri()));
            if (apiRoute.getRewritePath() != null) {
                final String[] strings = apiRoute.getRewritePath().split(":");
                route = route.before(rewritePath(strings[0], strings[1]));
            }
            final List<String> requestHeaders = apiRoute.getRequestHeaders();
            if (requestHeaders != null && !requestHeaders.isEmpty())
                for (String header : requestHeaders) {
                    final String[] headerParts = header.split(":", 2);
                    if (headerParts.length == 2)
                        route = route.before(addRequestHeader(headerParts[0], headerParts[1]));
                }
            final List<String> responseHeaders = apiRoute.getResponseHeader();
            if (responseHeaders != null && !responseHeaders.isEmpty())
                for (String header : responseHeaders) {
                    final String[] headerParts = header.split(":", 2);
                    if (headerParts.length == 2)
                        route = route.filter(addResponseHeader(headerParts[0], headerParts[1]));
                }
            final Integer status = apiRoute.getSetStatus();
            if (status != null)
                route = route.after(setStatus(status)); // This should not be after retry
            final Integer retry = apiRoute.getRetry();
            if (retry != null) {
                final RetryFilterFunctions.RetryConfig retryConfig = new RetryFilterFunctions.RetryConfig();
                if (apiRoute.getMethod() != null) {
                    retryConfig.setMethods(Set.of(HttpMethod.valueOf(apiRoute.getMethod())));
                } else {
                    retryConfig.setMethods(Set.of(HttpMethod.GET, HttpMethod.PATCH, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE));
                }
                retryConfig.setRetries(retry);
                retryConfig.setSeries(Set.of(HttpStatus.Series.CLIENT_ERROR, HttpStatus.Series.SERVER_ERROR));
                retryConfig.setExceptions(Set.of(Exception.class));
                //retryConfig.setCacheBody(true);
                route = route.filter(retry(retryConfig));
            }
            if (apiRoute.isRequestRateLimiter())
                route = route.before(addRequestHeader("X-RateLimit-Enabled", "true"))
                        .filter(rateLimit(c -> {
                            c.setCapacity(10);
                            c.setPeriod(ofSeconds(5));
                            c.setKeyResolver(request -> {
                                String s = request.headers().firstHeader("X-Forwarded-For");
                                if (s != null)
                                    return s;
                                return request.remoteAddress().map(it -> it.getAddress().getHostAddress()).orElse("unknown");
                            });
                        }));
            final CircuitBreaker circuitBreaker = apiRoute.getCircuitBreaker();
            if (circuitBreaker != null) {
                final CircuitBreakerFilterFunctions.CircuitBreakerConfig circuitBreakerConfig = new CircuitBreakerFilterFunctions.CircuitBreakerConfig();
                circuitBreakerConfig.setId(circuitBreaker.getRouteId());
                //circuitBreakerConfig.setId(circuitBreaker.getName());
                circuitBreakerConfig.setFallbackPath(circuitBreaker.getFallbackUri());
                circuitBreakerConfig.setStatusCodes(circuitBreaker.getStatusCodes());
                route = route
                        .before(fallbackHeaders())
                        .filter(circuitBreaker(circuitBreakerConfig));
                //.filter(circuitBreaker(circuitBreaker.getName(), circuitBreaker.getFallbackUri()));
                //.withAttribute(MvcUtils.GATEWAY_ROUTE_ID_ATTR, circuitBreaker.getName() != null ? circuitBreaker.getName(): "circuitbreakergatewayfallback");
            }
        }
        route = route.onError(Exception.class, (throwable, request) ->
                ServerResponse.status(HttpStatus.EXPECTATION_FAILED).build());
        return route.build();
    }

    @Bean
    public AsyncProxyManager<String> lettuceBasedProxyManager() {
        final RedisClient redisClient = RedisClient.create(RedisURI.builder()
                .withHost(redisProperties.getHost())
                .withPort(redisProperties.getPort())
                .withPassword(redisProperties.getPassword())
                .withSsl(false)
                .build());
        final StatefulRedisConnection<String, byte[]> redisConnection = redisClient.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
        final LettuceBasedProxyManager<String> build = LettuceBasedProxyManager.builderFor(redisConnection)
                .withExpirationStrategy(ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(1L)))
                .build();
        return build.asAsync();
    }

    @Bean
    public Supplier<BucketConfiguration> bucketConfiguration() {
        return () -> BucketConfiguration.builder().build();
    }
}
