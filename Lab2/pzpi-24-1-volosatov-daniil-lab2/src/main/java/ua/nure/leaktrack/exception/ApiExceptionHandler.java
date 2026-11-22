package ua.nure.leaktrack.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private final ProblemResponses problems;
    public ApiExceptionHandler(ProblemResponses problems) { this.problems = problems; }

    @ExceptionHandler(ApiException.class)
    ProblemDetail domain(ApiException error, HttpServletRequest request) {
        return problems.create(error.status(), error.code(), request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validation(MethodArgumentNotValidException error, HttpServletRequest request) {
        var problem = problems.create(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                request.getRequestURI(), request.getLocale());
        boolean uk = "uk".equals(request.getLocale().getLanguage());
        problem.setProperty("fieldErrors", error.getBindingResult().getFieldErrors().stream()
                .map(field -> Map.of("field", field.getField(), "code",
                        field.getCode() == null ? "Invalid" : field.getCode(),
                        "message", uk ? "Неприпустиме значення поля." : "Invalid field value.")).toList());
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ConstraintViolationException.class, HandlerMethodValidationException.class})
    ProblemDetail malformed(Exception error, HttpServletRequest request) {
        return problems.create(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict(HttpServletRequest request) {
        return problems.create(HttpStatus.CONFLICT, "DATA_CONFLICT", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail denied(HttpServletRequest request) {
        return problems.create(HttpStatus.FORBIDDEN, "ACCESS_DENIED", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ProblemDetail missing(HttpServletRequest request) {
        return problems.create(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ProblemDetail method(HttpServletRequest request) {
        return problems.create(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ProblemDetail notAcceptable(HttpServletRequest request) {
        return problems.create(HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ProblemDetail media(HttpServletRequest request) {
        return problems.create(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", request.getRequestURI(), request.getLocale());
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(HttpServletRequest request) {
        return problems.create(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", request.getRequestURI(), request.getLocale());
    }
}