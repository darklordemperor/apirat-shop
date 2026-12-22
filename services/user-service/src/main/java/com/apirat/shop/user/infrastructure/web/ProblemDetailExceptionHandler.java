package com.apirat.shop.user.infrastructure.web;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.user.domain.exception.UserBlockedException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ProblemDetailExceptionHandler {

    @ExceptionHandler(UserBlockedException.class)
    public ProblemDetail handleUserBlocked(UserBlockedException ex, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        problem.setTitle("User Blocked");
        problem.setType(URI.create("https://apirat.local/errors/user-blocked"));
        attachTracing(problem, request);
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Insufficient permissions");
        problem.setTitle("Forbidden");
        problem.setType(URI.create("https://apirat.local/errors/forbidden"));
        attachTracing(problem, request);
        return problem;
    }

    private void attachTracing(ProblemDetail problem, HttpServletRequest request) {
        Object requestId = request.getAttribute(HttpHeaderNames.X_REQUEST_ID);
        if (requestId != null) {
            problem.setProperty("requestId", requestId.toString());
        }
        problem.setProperty("timestamp", Instant.now().toString());
    }
}
