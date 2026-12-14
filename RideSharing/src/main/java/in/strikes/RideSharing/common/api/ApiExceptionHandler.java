package in.strikes.RideSharing.common.api;

import java.util.List;
import java.sql.SQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalidFields(MethodArgumentNotValidException ex) {
        var fields = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldError(error.getField(), error.getDefaultMessage())).toList();
        return ResponseEntity.badRequest().body(new ErrorResponse("VALIDATION_ERROR", "Invalid request", fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, IllegalArgumentException.class})
    ResponseEntity<ErrorResponse> invalidRequest(Exception ex) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request");
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(ResourceNotFoundException ex) {
        return response(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage());
    }

    @ExceptionHandler(OwnershipMismatchException.class)
    ResponseEntity<ErrorResponse> ownerMismatch(OwnershipMismatchException ex) {
        return response(HttpStatus.FORBIDDEN, "OWNER_MISMATCH", ex.getMessage());
    }

    @ExceptionHandler(InvalidRideStateException.class)
    ResponseEntity<ErrorResponse> invalidState(InvalidRideStateException ex) {
        return response(HttpStatus.CONFLICT, "INVALID_STATE", ex.getMessage());
    }

    @ExceptionHandler(NoAvailableDriverException.class)
    ResponseEntity<ErrorResponse> noDriver(NoAvailableDriverException ex) {
        return response(HttpStatus.CONFLICT, "NO_AVAILABLE_DRIVER", ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> integrity(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "customers_email_unique".equals(violation.getConstraintName())
                    && "23505".equals(violation.getSQLState())) {
                return response(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", "Customer email already exists");
            }
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "drivers_email_unique".equals(violation.getConstraintName())
                    && "23505".equals(violation.getSQLState())) {
                return response(HttpStatus.CONFLICT, "DUPLICATE_EMAIL", "Driver email already exists");
            }
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "rides_one_assigned_driver_idx".equals(violation.getConstraintName())
                    && "23505".equals(violation.getSQLState())) {
                return response(HttpStatus.CONFLICT, "DRIVER_ALREADY_ASSIGNED", "Driver already has an active ride");
            }
        }
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && ("55P03".equals(sql.getSQLState()) || "40P01".equals(sql.getSQLState()))) {
                return response(HttpStatus.SERVICE_UNAVAILABLE, "TEMPORARY_FAILURE", "Database is busy; please retry");
            }
        }
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    private ResponseEntity<ErrorResponse> response(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, message, List.of()));
    }
}
