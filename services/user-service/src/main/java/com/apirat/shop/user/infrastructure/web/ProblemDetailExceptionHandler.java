package com.apirat.shop.user.infrastructure.web;

import com.apirat.shop.support.web.ProblemDetailSupport;
import com.apirat.shop.user.application.port.IdentityProvider.IdentityProviderException;
import com.apirat.shop.user.application.port.OpenBusiness.OpenBusinessUnknownException;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.exception.UserBlockedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ProblemDetailExceptionHandler extends ProblemDetailSupport {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailExceptionHandler.class);

    @ExceptionHandler(UserBlockedException.class)
    public ProblemDetail handleUserBlocked(UserBlockedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "User Blocked", "user-blocked", ex.getMessage(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Not Found", "not-found", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessConflictException.class)
    public ProblemDetail handleConflict(BusinessConflictException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "Conflict", ex.code(), ex.getMessage(), request);
    }

    @ExceptionHandler(OpenBusinessUnknownException.class)
    public ProblemDetail handleOpenBusiness(OpenBusinessUnknownException ex, HttpServletRequest request) {
        log.warn("Another service did not answer", ex);
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Service Unavailable",
                "downstream-unavailable",
                ex.getMessage(),
                request);
    }

    @ExceptionHandler(IdentityProviderException.class)
    public ProblemDetail handleIdentityProvider(IdentityProviderException ex, HttpServletRequest request) {
        log.error("Identity provider call failed", ex);
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Identity Provider Unavailable",
                "identity-provider-unavailable",
                "No change was saved. Please try again.",
                request);
    }
}
