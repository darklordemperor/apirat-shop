package com.apirat.shop.gateway.filter;

import io.lettuce.core.RedisException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/** While Redis is gone nobody knows who is signed in. That passes, so it is no error of the gateway. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class SessionsUnavailableFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return chain.filter(exchange)
                .onErrorMap(
                        ex -> ex instanceof DataAccessException || ex instanceof RedisException,
                        ex -> new ResponseStatusException(
                                HttpStatus.SERVICE_UNAVAILABLE, "The logins cannot be read right now", ex));
    }
}
