package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.customer.CustomerService;
import in.strikes.RideSharing.common.api.ResourceNotFoundException;
import in.strikes.RideSharing.common.api.OwnershipMismatchException;
import in.strikes.RideSharing.ride.dto.RideRequest;
import in.strikes.RideSharing.ride.dto.RideResponse;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RideService {
    private static final int MAX_ATTEMPTS = 3;
    private final RideRepository rides;
    private final CustomerService customers;
    private final FareCalculator fare;
    private final RideReferenceGenerator references;
    private final TransactionTemplate transaction;

    public RideService(RideRepository rides, CustomerService customers, FareCalculator fare,
                       RideReferenceGenerator references, PlatformTransactionManager manager) {
        this.rides = rides;
        this.customers = customers;
        this.fare = fare;
        this.references = references;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public RideResponse request(RideRequest request) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            UUID reference = references.next();
            try {
                return transaction.execute(status -> {
                    var customer = customers.findById(request.customerId());
                    var ride = new Ride(reference, customer, request.pickup(), request.destination(), request.distanceKm(), fare.calculate(request.distanceKm()));
                    return RideResponse.from(rides.saveAndFlush(ride));
                });
            } catch (DataIntegrityViolationException ex) {
                if (!referenceCollision(ex) || attempt == MAX_ATTEMPTS) throw ex;
            }
        }
        throw new IllegalStateException("Ride reference retry exhausted");
    }

    @Transactional
    public RideResponse cancelRequested(UUID reference, long customerId) {
        Ride ride = rides.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
        customers.findById(customerId);
        if (!ride.getCustomer().getId().equals(customerId)) {
            throw new OwnershipMismatchException("Customer does not own this ride");
        }
        ride.cancelRequested();
        return RideResponse.from(ride);
    }

    private boolean referenceCollision(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState()) && "rides_reference_unique".equals(violation.getConstraintName())) return true;
        }
        return false;
    }
}
