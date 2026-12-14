package in.strikes.RideSharing.driver;

import in.strikes.RideSharing.driver.dto.DriverRequest;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DriverServiceTest {
    @Test void registersNormalizedDriverAsAvailable() {
        DriverRepository repository = mock(DriverRepository.class);
        when(repository.saveAndFlush(any(Driver.class))).thenAnswer(call -> call.getArgument(0));
        Driver driver = new DriverService(repository).register(new DriverRequest(
                " Ravi ", " RAVI@EXAMPLE.COM ", " 123 ", " Sedan ", " ABC-123 "));
        assertEquals("Ravi", driver.getName());
        assertEquals("ravi@example.com", driver.getEmail());
        assertEquals("123", driver.getPhone());
        assertEquals("Sedan", driver.getVehicleDescription());
        assertEquals("ABC-123", driver.getVehicleRegistrationNumber());
        assertEquals(DriverAvailability.AVAILABLE, driver.getAvailability());
    }
}
