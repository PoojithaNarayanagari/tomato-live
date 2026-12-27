package com.tomato.live.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<?> handleApi(ApiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(Map.of("error", Map.of("code", ex.getCode(), "message", ex.getMessage())));
    }

    @ExceptionHandler({
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class })
    public ResponseEntity<?> handleBadRequest(Exception ex) {
        return ResponseEntity.status(400)
                .body(Map.of("error", Map.of("code", "BAD_REQUEST", "message", "Malformed request")));
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<?> handleNotFound(Exception ex) {
        return ResponseEntity.status(404)
                .body(Map.of("error", Map.of("code", "NOT_FOUND", "message", "No such endpoint")));
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> handleMethod(Exception ex) {
        return ResponseEntity.status(405)
                .body(Map.of("error", Map.of("code", "METHOD_NOT_ALLOWED", "message", "Method not allowed")));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleOther(Exception ex) {
        return ResponseEntity.status(500)
                .body(Map.of("error", Map.of("code", "INTERNAL", "message", "Unexpected error")));
    }
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidation(org.springframework.web.bind.MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .orElse("Invalid request");
        return ResponseEntity.status(400)
                .body(Map.of("error", Map.of("code", "VALIDATION_ERROR", "message", msg)));
    }
}