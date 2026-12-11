package com.ct.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.List;

/**
 * Turns every error into one response shape (RFC 9457 problem+json), with status and message taken
 * from {@link ErrorCode}:
 *
 * <pre>{@code
 * {
 *   "status": 400,
 *   "title": "Bad Request",
 *   "detail": "Some fields are missing or invalid",
 *   "instance": "/auth/login",
 *   "code": "VALIDATION_FAILED",
 *   "errors": ["otp must be 4 to 8 digits"]      // only for validation errors
 * }
 * }</pre>
 *
 * <p>Spring Security's 401/403 responses are routed here too (see {@code SecurityConfig}), so even
 * errors raised before a controller runs use the same codes.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ---------- our own errors ----------

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> handleApi(ApiException ex, WebRequest request) {
        return respond(ex.getErrorCode(), List.of(), new HttpHeaders(), request);
    }

    // ---------- security ----------

    /** No token (UNAUTHENTICATED) or a bad, expired or revoked one (INVALID_TOKEN). */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Object> handleAuthentication(AuthenticationException ex, WebRequest request) {
        ErrorCode code = ex instanceof OAuth2AuthenticationException
                ? ErrorCode.INVALID_TOKEN
                : ErrorCode.UNAUTHENTICATED;
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        return respond(code, List.of(), headers, request);
    }

    /** Logged in, but the role on this project doesn't allow the action. */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        return respond(ErrorCode.ACCESS_DENIED, List.of(), new HttpHeaders(), request);
    }

    // ---------- database ----------

    /** A unique constraint lost a race, e.g. the same phone added twice at once. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleConstraint(DataIntegrityViolationException ex, WebRequest request) {
        log.warn("Constraint violation: {}", ex.getMostSpecificCause().getMessage());
        return respond(ErrorCode.DATA_CONFLICT, List.of(), new HttpHeaders(), request);
    }

    /** Someone else saved the same row first (version mismatch). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleOptimisticLock(OptimisticLockingFailureException ex, WebRequest request) {
        return respond(ErrorCode.CONCURRENT_UPDATE, List.of(), new HttpHeaders(), request);
    }

    // ---------- anything else ----------

    /** Unexpected failure: log the full stack trace, but never leak internals to the client. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unhandled error on {}", pathOf(request), ex);
        return respond(ErrorCode.INTERNAL_ERROR, List.of(), new HttpHeaders(), request);
    }

    // ---------- validation ----------

    /** Invalid request body on endpoints that validate only the body. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        List<String> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .toList();
        return respond(ErrorCode.VALIDATION_FAILED, errors, headers, request);
    }

    /**
     * Invalid input on endpoints that also validate path variables; Spring then reports body and
     * path errors together here instead of in {@link #handleMethodArgumentNotValid}.
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers,
                                                                            HttpStatusCode status,
                                                                            WebRequest request) {
        List<String> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result instanceof ParameterErrors bodyErrors
                        ? bodyErrors.getFieldErrors().stream()
                                .map(error -> error.getField() + " " + error.getDefaultMessage())
                        : result.getResolvableErrors().stream()
                                .map(error -> result.getMethodParameter().getParameterName()
                                        + " " + error.getDefaultMessage()))
                .sorted()
                .toList();
        return respond(ErrorCode.VALIDATION_FAILED, errors, headers, request);
    }

    // ---------- other Spring MVC errors (bad JSON, wrong method, unknown URL, ...) ----------

    /**
     * Every other Spring MVC error passes through here; map it to our code, keeping Spring's headers
     * (e.g. {@code Allow} on 405).
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex,
                                                             Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        List<String> errors = ex instanceof TypeMismatchException mismatch
                ? List.of(parameterName(mismatch) + " has an invalid value")
                : List.of();
        return respond(codeFor(ex, statusCode), errors, headers, request);
    }

    private static ErrorCode codeFor(Exception ex, HttpStatusCode statusCode) {
        if (ex instanceof NoResourceFoundException) {
            return ErrorCode.ENDPOINT_NOT_FOUND;
        }
        if (ex instanceof HttpRequestMethodNotSupportedException) {
            return ErrorCode.METHOD_NOT_ALLOWED;
        }
        if (ex instanceof HttpMediaTypeNotSupportedException) {
            return ErrorCode.UNSUPPORTED_MEDIA_TYPE;
        }
        if (ex instanceof HttpMessageNotReadableException) {
            return ErrorCode.MALFORMED_REQUEST;
        }
        if (ex instanceof TypeMismatchException) {
            return ErrorCode.VALIDATION_FAILED;
        }
        if (ex instanceof MaxUploadSizeExceededException) {
            return ErrorCode.FILE_TOO_LARGE;
        }
        if (ex instanceof MissingServletRequestPartException) {
            return ErrorCode.FILE_REQUIRED;
        }
        return statusCode.is4xxClientError() ? ErrorCode.BAD_REQUEST : ErrorCode.INTERNAL_ERROR;
    }

    private static String parameterName(TypeMismatchException ex) {
        if (ex instanceof MethodArgumentTypeMismatchException argument) {
            return argument.getName();
        }
        return ex.getPropertyName() != null ? ex.getPropertyName() : "value";
    }

    // ---------- response building ----------

    private static ResponseEntity<Object> respond(ErrorCode code, List<String> errors,
                                                  HttpHeaders headers, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), code.message());
        problem.setProperty("code", code.name());
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        String path = pathOf(request);
        if (path != null) {
            problem.setInstance(URI.create(path));
        }
        return ResponseEntity.status(code.status())
                .headers(headers)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static String pathOf(WebRequest request) {
        return request instanceof ServletWebRequest servlet ? servlet.getRequest().getRequestURI() : null;
    }
}
