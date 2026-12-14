package in.strikes.RideSharing.customer;

import in.strikes.RideSharing.common.api.ResourceNotFoundException;
import in.strikes.RideSharing.customer.dto.CustomerRequest;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CustomerServiceTest {
    private final CustomerRepository repository = mock(CustomerRepository.class);
    private final CustomerService service = new CustomerService(repository);

    @Test void savesNormalizedCustomer() {
        when(repository.saveAndFlush(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var customer = service.register(new CustomerRequest(" Asha ", " ASHA@EXAMPLE.COM ", " 123 "));
        assertEquals("Asha", customer.getName());
        assertEquals("asha@example.com", customer.getEmail());
        assertEquals("123", customer.getPhone());
    }

    @Test void missingCustomerIsNotFound() {
        when(repository.findById(42L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.findById(42));
    }
}
