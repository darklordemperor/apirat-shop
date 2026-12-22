package com.apirat.shop.order.infrastructure.client;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Relays the signed-in user's token and the request id to other services of this platform.
 */
public class RequestContextInterceptor implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken authentication) {
            request.getHeaders().setBearerAuth(authentication.getToken().getTokenValue());
        }
        String requestId = MDC.get("requestId");
        if (requestId != null) {
            request.getHeaders().set(HttpHeaderNames.X_REQUEST_ID, requestId);
        }
        return execution.execute(request, body);
    }
}
