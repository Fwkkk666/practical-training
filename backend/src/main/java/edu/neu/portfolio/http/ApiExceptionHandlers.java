package edu.neu.portfolio.http;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandlers {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandlers.class);

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiReply<Void>> handle(Exception exception, HttpServletRequest request) {
        if (exception instanceof AccessDeniedException) return ApiError.FORBIDDEN.response(request);
        if (exception instanceof HttpMessageNotReadableException || exception instanceof MethodArgumentTypeMismatchException) {
            return ApiError.BAD_REQUEST.response(request);
        }
        if (exception instanceof DataIntegrityViolationException) return ApiError.CONFLICT.response(request);
        if (exception instanceof ErrorResponse failure) {
            int status = failure.getStatusCode().value();
            return ResponseEntity.status(status)
                    .body(ApiReply.error(request, ApiError.forStatus(status)));
        }
        log.error("Request {} failed ({})", RequestIdFilter.id(request), exception.getClass().getSimpleName());
        return ApiError.INTERNAL_ERROR.response(request);
    }
}

@RestController
class ApiErrorController implements ErrorController {
    @RequestMapping("/error")
    ResponseEntity<ApiReply<Void>> error(HttpServletRequest request) {
        Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int status = value instanceof Integer code ? code : 404;
        return ResponseEntity.status(status)
                .body(ApiReply.error(request, ApiError.forStatus(status)));
    }
}
