package in.strikes.RideSharing.ride;

import jakarta.validation.Validation;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FareCalculatorTest {
    @Test void calculatesAndRoundsHalfUp() {
        var calculator = new FareCalculator(new FareProperties(new BigDecimal("50.00"), new BigDecimal("10.00")));
        assertEquals(new BigDecimal("100.00"), calculator.calculate(new BigDecimal("5.00")));
        var rounding = new FareCalculator(new FareProperties(new BigDecimal("0.00"), new BigDecimal("0.50")));
        assertEquals(new BigDecimal("0.01"), rounding.calculate(new BigDecimal("0.01")));
    }

    @Test void rejectsInvalidFareConfiguration() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertFalse(validator.validate(new FareProperties(new BigDecimal("-0.01"), BigDecimal.ZERO)).isEmpty());
            assertFalse(validator.validate(new FareProperties(BigDecimal.ZERO, new BigDecimal("100000.00"))).isEmpty());
            assertFalse(validator.validate(new FareProperties(new BigDecimal("1.001"), BigDecimal.ZERO)).isEmpty());
            assertFalse(validator.validate(new FareProperties(null, BigDecimal.ZERO)).isEmpty());
            assertTrue(validator.validate(new FareProperties(new BigDecimal("99999.99"), BigDecimal.ZERO)).isEmpty());
        }
    }

    @Test void rejectsCalculatedOverflow() {
        var calculator = new FareCalculator(new FareProperties(new BigDecimal("99999.99"), new BigDecimal("99999.99")));
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(new BigDecimal("100000000")));
    }
}
