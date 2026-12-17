package com.commerce.identity.common.advice;


import com.commerce.identity.common.dto.response.ErrorResponse;
import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.common.exception.ResourceNotFoundException;
import com.commerce.identity.security.refresh.InvalidRefreshTokenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFoundException (ResourceNotFoundException ex , HttpServletRequest request) {
        log.warn("Resource not found : {}", ex.getMessage());
        ErrorResponse errorResponse =  ErrorResponse.of(HttpStatus.NOT_FOUND.value() , HttpStatus.NOT_FOUND.getReasonPhrase() , ex.getMessage() , request.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }


    @ExceptionHandler(ResourceAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleResourceAlreadyExistsException (ResourceAlreadyExistsException ex , HttpServletRequest request) {
        log.warn("Resource already exists: {}", ex.getMessage());
        ErrorResponse errorResponse =  ErrorResponse.of(HttpStatus.CONFLICT.value() , HttpStatus.CONFLICT.getReasonPhrase() , ex.getMessage() , request.getRequestURI());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponse);
    }

    //     @Valid @RequestBody failure
//
//  Kab trigger hota hai
//
//  Jab POST/PUT request ka JSON body validation annotations fail karein.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValidException (MethodArgumentNotValidException ex , HttpServletRequest request) {
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        fe -> fe.getDefaultMessage() == null ? "invalid" : fe.getDefaultMessage(),
                        (a, b) -> a
                ));

        log.warn("Validation failed: {}", fieldErrors);
        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Validation Failed",
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    //    jb on query/path pe koi glt input pass kre
//
//  Concrete example
//
//  Controller setup:
//  @RestController
//  @Validated   // ← class-level, enables @Constraint checks on method params
//  public class ProductController {
//
//      @GetMapping("/products")
//      public PageResponse<ProductResponse> search(
//              @RequestParam @Size(min = 3, max = 50) String query,
//              @RequestParam @Min(0) int page,
//              @RequestParam @Max(100) int size
//      ) { ... }
//  }
//
//  Bad request:
//  curl "/api/v1/products?query=a&page=-1&size=500"
//
//  - query size 1 (min 3) ❌
//  - page negative ❌
//  - size exceeds 100 ❌
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolationException (ConstraintViolationException ex , HttpServletRequest request) {
        Map<String, String> fieldErrors = ex.getConstraintViolations().stream()

                .collect(Collectors.toMap(

                        v -> v.getPropertyPath().toString(),

                        ConstraintViolation::getMessage,

                        (a, b) -> a

                ));

        log.warn("Constraint violation: {}", fieldErrors);
        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Validation Failed",
                request.getRequestURI(),
                fieldErrors
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }


    //Jab path/query parameter ki type conversion fail ho — Spring URL string se target type mein cast nahi kar paye.
//    GetMapping("/products/{id}")
//  public ProductResponse getProduct(@PathVariable Long id) { ... }
//                                     ↑ expects Long
//
//  Bad request:
//  curl "/api/v1/products/abc"
//                         ↑ "abc" is not a number
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatchException (MethodArgumentTypeMismatchException ex , HttpServletRequest request) {
        String error = "Invalid value for parameter " + ex.getName();
        log.warn("Type mismatch {}", error);
        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
//                "Validation Failed",
                error,
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

//     ExceptionTranslationFilter only catches exceptions from filters BELOW it in the chain. Method-level AOP exceptions happen AFTER the filter chain — too late for
//  AccessDeniedHandler to help.
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request) {
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "Access denied",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationException(
            AuthenticationException ex, HttpServletRequest request) {
        log.warn("Authentication failed: {}", ex.getMessage());
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                "Invalid credentials",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

//    similarly for all others like credentialexpired etc
    @ExceptionHandler(LockedException.class)
    public ResponseEntity<ErrorResponse> handleLocked(LockedException ex , HttpServletRequest request) {

        log.warn("Your account is locked. Please contact support{}", ex.getMessage());
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                "Your account is locked. Please contact support.",
                request.getRequestURI()
        );

        return ResponseEntity.status(HttpStatus.FORBIDDEN)      // 403
                .body(body);
    }


    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(
            InvalidRefreshTokenException ex, HttpServletRequest request) {
        log.warn("Refresh token invalid: {}", ex.getMessage());
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(AuthorizationDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AuthorizationDeniedException ex, HttpServletRequest request) {
        log.warn("Access denied at {}: {}", request.getRequestURI(), ex.getMessage());
        ErrorResponse errorResponse = ErrorResponse.of(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "Access Denied",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(errorResponse);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedException (Exception ex , HttpServletRequest request) {
        log.error("Unhandled exception at {}", request.getRequestURI(), ex);
        ErrorResponse errorResponse =  ErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value() ,
                HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase() ,
                "An unexpected error occurred" ,
                request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }

}

