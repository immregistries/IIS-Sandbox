// GlobalExceptionHandler.java
// ------------------------------------------------------------
// Spring @RestControllerAdvice that catches any uncaught exception
// from a REST controller, logs the error, and returns a standard
// JSON error payload. The payload contains:
//   - code:      HTTP status code (int)
//   - message:   Human‑readable error message
//   - type:      Exception class name
//   - timestamp: ISO‑8601 instant when the error occurred
//   - traceId:   Unique identifier for correlating logs
// ------------------------------------------------------------

package org.immregistries.iis.kernal.web.exception;

import org.immregistries.iis.kernal.IisRequestAttribute;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;

import java.time.Instant;
import java.util.UUID;

/**
 * Global exception handler for REST controllers.
 * <p>
 * Any exception not explicitly handled by a controller method bubbles up
 * to this advice. The handler logs the exception (including stack trace)
 * and returns a consistent JSON error object that clients can rely on.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Message fragment Spring MVC uses when a required {@code @RequestAttribute} is absent,
     * e.g. "Missing request attribute 'reqTenant' of type Tenant".
     */
    private static final String MISSING_TENANT_ATTRIBUTE =
            "request attribute '" + IisRequestAttribute.TENANT_REQUEST_ATTRIBUTE + "'";

    /**
     * A REST endpoint that requires the request tenant was reached without one: the caller is
     * not logged in, or is logged in but does not own the tenant in the URL. Answer 401 instead
     * of letting the catch-all below turn it into a 500. Endpoints that authenticate later in
     * the request (SOAP credentials, Smart Health Link passcodes) declare the tenant attribute
     * as optional and never raise this exception.
     */
    @ExceptionHandler(ServletRequestBindingException.class)
    public ResponseEntity<ErrorResponse> handleBindingException(ServletRequestBindingException ex, WebRequest request) {
        if (ex.getMessage() != null && ex.getMessage().contains(MISSING_TENANT_ATTRIBUTE)) {
            String traceId = UUID.randomUUID().toString();
            ErrorResponse body = new ErrorResponse(
                    HttpStatus.UNAUTHORIZED.value(),
                    "Authentication required for this tenant",
                    ex.getClass().getSimpleName(),
                    Instant.now().toString(),
                    traceId);
            return new ResponseEntity<>(body, HttpStatus.UNAUTHORIZED);
        }
        return handleException(ex, request);
    }

    /**
     * Catch‑all handler for any {@link Exception} thrown from a REST endpoint.
     *
     * @param ex      the exception that was thrown
     * @param request the current web request (unused but allows future extension)
     * @return a {@link ResponseEntity} containing a structured error response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex, WebRequest request) {
        // Log the full stack trace for diagnostics.
        logger.error("Unhandled exception in REST controller", ex);

        // Generate a correlation identifier to tie logs and the HTTP response together.
        String traceId = UUID.randomUUID().toString();

        // Build a minimal yet useful error payload.
        ErrorResponse body = new ErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                ex.getMessage(),
                ex.getClass().getSimpleName(),
                Instant.now().toString(),
                traceId);

        return new ResponseEntity<>(body, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Simple DTO representing the JSON error structure returned to clients.
     */
    public static class ErrorResponse {
        private final int code;
        private final String message;
        private final String type;
        private final String timestamp;
        private final String traceId;

        public ErrorResponse(int code, String message, String type, String timestamp, String traceId) {
            this.code = code;
            this.message = message;
            this.type = type;
            this.timestamp = timestamp;
            this.traceId = traceId;
        }

        public int getCode() { return code; }
        public String getMessage() { return message; }
        public String getType() { return type; }
        public String getTimestamp() { return timestamp; }
        public String getTraceId() { return traceId; }
    }
}
