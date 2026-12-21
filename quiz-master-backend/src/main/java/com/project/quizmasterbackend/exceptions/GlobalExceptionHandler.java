package com.project.quizmasterbackend.exceptions;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> notFound(NotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("NOT_FOUND", e.getMessage()));
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiError> noRoute(Exception e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of("NOT_FOUND", "No such endpoint"));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> method(Exception e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(ApiError.of("METHOD_NOT_ALLOWED", "Method not allowed"));
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiError> conflict(ConflictException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("CONFLICT", e.getMessage()));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> api(ApiException e) {
        ResponseEntity.BodyBuilder answer = ResponseEntity.status(e.status());
        // Phase 16.4: SEC_RATE_LIMITED tells the client when to try again.
        if (e instanceof com.project.quizmasterbackend.apisec.SecException s && s.retryAfterSeconds() > 0) {
            answer.header("Retry-After", Integer.toString(s.retryAfterSeconds()));
        }
        return answer.body(ApiError.withData(e.code(), e.getMessage(), e.data()));
    }

    @ExceptionHandler(GoneException.class)
    public ResponseEntity<ApiError> gone(GoneException e) {
        return ResponseEntity.status(HttpStatus.GONE).body(ApiError.of(e.code(), e.getMessage()));
    }

    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<ApiError> fieldValidation(FieldValidationException e) {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_FAILED", "Request has invalid fields", e.getFields()));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tooLarge(Exception e, jakarta.servlet.http.HttpServletRequest request) {
        String message = isCsvUpload(request) ? "The file must be 1 MB or smaller"
                : isNoteUpload(request) ? "The PDF must be 20 MB or smaller" : "Image must be 2 MB or smaller";
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_FAILED", "Request has invalid fields",
                Map.of("file", message)));
    }

    @ExceptionHandler({org.springframework.web.multipart.MultipartException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    public ResponseEntity<ApiError> badUpload(Exception e, jakarta.servlet.http.HttpServletRequest request) {
        String message = isCsvUpload(request) ? "Choose a CSV file to upload" : isNoteUpload(request) ? "Choose a PDF file to upload" : "Choose an image to upload";
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_FAILED", "Request has invalid fields",
                Map.of("file", message)));
    }

    /** The PDF of a learning note: PUT /api/learning/items/{id}/file. */
    private static boolean isNoteUpload(jakarta.servlet.http.HttpServletRequest request) {
        return request != null && request.getRequestURI() != null && request.getRequestURI().startsWith("/api/learning/items/") && request.getRequestURI().endsWith("/file");
    }

    private static boolean isCsvUpload(jakarta.servlet.http.HttpServletRequest request) {
        return request != null && request.getRequestURI() != null && (request.getRequestURI().startsWith("/api/org/imports") || request.getRequestURI().startsWith("/api/org/questions/import"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalid(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(f -> fields.putIfAbsent(f.getField(), f.getDefaultMessage()));
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_FAILED", "Request has invalid fields", fields));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> constraint(ConstraintViolationException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getConstraintViolations().forEach(v -> fields.putIfAbsent(v.getPropertyPath().toString(), v.getMessage()));
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_FAILED", "Request has invalid fields", fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            HttpMediaTypeNotSupportedException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiError> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(ApiError.of("BAD_REQUEST", "Malformed request"));
    }

    /** A required query parameter that is missing or empty (for example ?quizId=) is the caller's mistake, not a server error. */
    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> missingParameter(org.springframework.web.bind.MissingServletRequestParameterException e) {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION", e.getParameterName() + " is required"));
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    public ResponseEntity<ApiError> badLogin(Exception e) {
        // Same message for wrong password, unknown user and disabled account: no account enumeration.
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of("INVALID_CREDENTIALS", "Invalid username or password"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> forbidden(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiError.of("FORBIDDEN", "Access denied"));
    }

    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> staleWrite(Exception e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("CONFLICT", "Someone else changed this at the same time. Reload it and try again."));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> integrity(DataIntegrityViolationException e) {
        log.warn("Data integrity violation: {}", e.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of("CONFLICT", "The change conflicts with existing data"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unhandled error", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiError.of("INTERNAL_ERROR", "Something went wrong"));
    }
}
