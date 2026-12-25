package com.apirat.shop.support.web;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.support.persistence.DatabaseFailure;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Problem responses shared by all services. Each service extends it and maps its own domain exceptions.
 */
public abstract class ProblemDetailSupport extends ResponseEntityExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", "forbidden", "Insufficient permissions", request);
    }

    /** Whoever asks may try again soon. Any other failure of a statement is a mistake of ours and stays a 500. */
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<ProblemDetail> handleDatabase(RuntimeException ex, HttpServletRequest request) {
        if (!DatabaseFailure.isTemporary(ex)) {
            throw ex;
        }
        logger.warn("The database did not answer in time", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .body(problem(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Service Unavailable",
                        "database-unavailable",
                        "The database did not answer in time",
                        request));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult()
                .getFieldErrors()
                .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail body = ex.getBody();
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem && request instanceof ServletWebRequest servletRequest) {
            attachTracing(problem, servletRequest.getRequest());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    protected ProblemDetail problem(
            HttpStatus status, String title, String type, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(typeOf(type));
        attachTracing(problem, request);
        return problem;
    }

    /** The last part is the code by which the frontend finds its own text (problem.ts). */
    static URI typeOf(String code) {
        return URI.create("https://apirat.local/errors/" + code);
    }

    private void attachTracing(ProblemDetail problem, HttpServletRequest request) {
        Object requestId = request.getAttribute(HttpHeaderNames.X_REQUEST_ID);
        if (requestId != null) {
            problem.setProperty("requestId", requestId.toString());
        }
        problem.setProperty("timestamp", Instant.now().toString());
    }
}
