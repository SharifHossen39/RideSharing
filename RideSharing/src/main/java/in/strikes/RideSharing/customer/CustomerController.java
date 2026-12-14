package in.strikes.RideSharing.customer;

import in.strikes.RideSharing.customer.dto.CustomerRequest;
import in.strikes.RideSharing.customer.dto.CustomerResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerService service;
    public CustomerController(CustomerService service) { this.service = service; }

    @PostMapping
    public ResponseEntity<CustomerResponse> register(@Valid @RequestBody CustomerRequest request) {
        CustomerResponse response = CustomerResponse.from(service.register(request));
        return ResponseEntity.created(URI.create("/api/customers/" + response.id())).body(response);
    }

    @GetMapping("/{customerId}")
    public CustomerResponse get(@PathVariable long customerId) {
        if (customerId <= 0) throw new IllegalArgumentException("Customer ID must be positive");
        return CustomerResponse.from(service.findById(customerId));
    }
}
