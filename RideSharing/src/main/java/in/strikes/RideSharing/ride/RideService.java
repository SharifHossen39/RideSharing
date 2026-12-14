package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.customer.CustomerService;
import in.strikes.RideSharing.common.api.ResourceNotFoundException;
import in.strikes.RideSharing.common.api.OwnershipMismatchException;
import in.strikes.RideSharing.common.api.InvalidRideStateException;
import in.strikes.RideSharing.common.api.NoAvailableDriverException;
import in.strikes.RideSharing.driver.DriverRepository;
import in.strikes.RideSharing.ride.dto.RideRequest;
import in.strikes.RideSharing.ride.dto.RideResponse;
import in.strikes.RideSharing.ride.dto.RideSummaryResponse;
import java.util.List;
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
    private final DriverRepository drivers;
    private final RideSummaryRepository summary;
    private final TransactionTemplate transaction;

    public RideService(RideRepository rides, CustomerService customers, FareCalculator fare,
                       RideReferenceGenerator references, DriverRepository drivers, RideSummaryRepository summary, PlatformTransactionManager manager) {
        this.rides = rides;
        this.customers = customers;
        this.fare = fare;
        this.references = references;
        this.drivers = drivers;
        this.summary = summary;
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
    public RideResponse cancel(UUID reference, long customerId) {
        Ride ride = rides.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
        customers.findById(customerId);
        if (!ride.getCustomer().getId().equals(customerId)) {
            throw new OwnershipMismatchException("Customer does not own this ride");
        }
        if (ride.getStatus() != RideStatus.REQUESTED && ride.getStatus() != RideStatus.ASSIGNED) {
            throw new InvalidRideStateException("Ride cannot be cancelled in " + ride.getStatus() + " status");
        }
        if (ride.getStatus() == RideStatus.ASSIGNED) {
            var driver = drivers.findByIdForUpdate(ride.getDriver().getId())
                    .orElseThrow(() -> new IllegalStateException("Assigned driver not found"));
            driver.markAvailable();
        }
        ride.cancel();
        return RideResponse.from(ride);
    }

    @Transactional
    public RideResponse complete(UUID reference) {
        Ride ride = rides.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
        if (ride.getStatus() != RideStatus.ASSIGNED) {
            throw new InvalidRideStateException("Ride cannot be completed in " + ride.getStatus() + " status");
        }
        var driver = drivers.findByIdForUpdate(ride.getDriver().getId())
                .orElseThrow(() -> new IllegalStateException("Assigned driver not found"));
        driver.markAvailable();
        ride.complete();
        return RideResponse.from(ride);
    }

    @Transactional
    public RideResponse assign(UUID reference) {
        Ride ride = rides.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
        if (ride.getStatus() != RideStatus.REQUESTED) {
            throw new InvalidRideStateException("Ride cannot be assigned in " + ride.getStatus() + " status");
        }
        var driver = drivers.findFirstAvailableForUpdate().orElseThrow(NoAvailableDriverException::new);
        driver.markBusy();
        ride.assign(driver);
        return RideResponse.from(ride);
    }

    @Transactional(readOnly = true)
    public List<RideResponse> history(long customerId) {
        if (customerId <= 0) throw new IllegalArgumentException("Customer ID must be positive");
        customers.findById(customerId);
        return rides.findHistory(customerId).stream().map(RideResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public RideSummaryResponse summary() { return summary.summarize(); }

    private boolean referenceCollision(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState()) && "rides_reference_unique".equals(violation.getConstraintName())) return true;
        }
        return false;
    }
}
