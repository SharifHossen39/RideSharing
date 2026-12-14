package in.strikes.RideSharing.common.api;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiExceptionHandlerTest {
    @Test void unrelatedIntegrityViolationIsNotReportedAsDuplicateEmail() {
        var cause = new org.hibernate.exception.ConstraintViolationException(
                "constraint", new SQLException("test", "23505"), "other_constraint");
        var result = new ApiExceptionHandler().integrity(new DataIntegrityViolationException("test", cause));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, result.getStatusCode());
        assertEquals("INTERNAL_ERROR", result.getBody().code());
    }
}
