package in.strikes.RideSharing.customer;

import in.strikes.RideSharing.customer.dto.CustomerRequest;
import in.strikes.RideSharing.common.api.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {
    private final CustomerRepository customers;
    public CustomerService(CustomerRepository customers) { this.customers = customers; }

    public Customer register(CustomerRequest request) {
        return customers.saveAndFlush(new Customer(request.name(), request.email(), request.phone()));
    }

    @Transactional(readOnly = true)
    public Customer findById(long id) {
        return customers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }
}
