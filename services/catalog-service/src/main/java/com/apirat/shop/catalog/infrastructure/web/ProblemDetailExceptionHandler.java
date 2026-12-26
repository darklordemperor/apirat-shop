package com.apirat.shop.catalog.infrastructure.web;

import com.apirat.shop.catalog.application.port.PictureStorageException;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.exception.SellerBlockedException;
import com.apirat.shop.support.web.ProblemDetailSupport;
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

    @ExceptionHandler(SellerBlockedException.class)
    public ProblemDetail handleSellerBlocked(SellerBlockedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "Seller Blocked", "seller-blocked", ex.getMessage(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Not Found", "not-found", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessConflictException.class)
    public ProblemDetail handleConflict(BusinessConflictException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "Conflict", ex.code(), ex.getMessage(), request);
    }

    @ExceptionHandler(PictureStorageException.class)
    public ProblemDetail handleStorage(PictureStorageException ex, HttpServletRequest request) {
        log.error("Picture storage failed", ex);
        return problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Service Unavailable",
                "downstream-unavailable",
                ex.getMessage(),
                request);
    }

    @ExceptionHandler(InvalidProductException.class)
    public ProblemDetail handleInvalidProduct(InvalidProductException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid Product", ex.code(), ex.getMessage(), request);
    }
}
