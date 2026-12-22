package com.apirat.shop.user.infrastructure.web;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.user.application.port.IdentityProvider.IdentityProviderException;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.exception.UserBlockedException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ProblemDetailExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailExceptionHandler.class);

    @ExceptionHandler(UserBlockedException.class)
    public ProblemDetail handleUserBlocked(UserBlockedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "User Blocked", "user-blocked", ex.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", "forbidden", "Insufficient permissions", request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Not Found", "not-found", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessConflictException.class)
    public ProblemDetail handleConflict(BusinessConflictException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "Conflict", "conflict", ex.getMessage(), request);
    }

    @ExceptionHandler(IdentityProviderException.class)
    public ProblemDetail handleIdentityProvider(IdentityProviderException ex, HttpServletRequest request) {
        log.error("Identity provider call failed", ex);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Identity Provider Unavailable",
                "identity-provider-unavailable", "No change was saved. Please try again.", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request
    ) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail body = ex.getBody();
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request
    ) {
        if (body instanceof ProblemDetail problem && request instanceof ServletWebRequest servletRequest) {
            attachTracing(problem, servletRequest.getRequest());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private ProblemDetail problem(
            HttpStatus status,
            String title,
            String type,
            String detail,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("https://apirat.local/errors/" + type));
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
