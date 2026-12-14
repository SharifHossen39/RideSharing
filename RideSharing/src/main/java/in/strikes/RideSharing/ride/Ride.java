package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.customer.Customer;
import in.strikes.RideSharing.driver.Driver;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "rides")
public class Ride {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private UUID reference;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "customer_id", nullable = false) private Customer customer;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "driver_id") private Driver driver;
    @Column(nullable = false, length = 500) private String pickup;
    @Column(nullable = false, length = 500) private String destination;
    @Column(name = "distance_km", nullable = false, precision = 8, scale = 2) private BigDecimal distanceKm;
    @Column(name = "estimated_fare", nullable = false, precision = 12, scale = 2) private BigDecimal estimatedFare;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private RideStatus status;

    protected Ride() { }
    public Ride(UUID reference, Customer customer, String pickup, String destination, BigDecimal distanceKm, BigDecimal estimatedFare) {
        this.reference = reference;
        this.customer = customer;
        this.pickup = pickup;
        this.destination = destination;
        this.distanceKm = distanceKm;
        this.estimatedFare = estimatedFare;
        this.status = RideStatus.REQUESTED;
    }
    public UUID getReference() { return reference; }
    public Customer getCustomer() { return customer; }
    public Driver getDriver() { return driver; }
    public String getPickup() { return pickup; }
    public String getDestination() { return destination; }
    public BigDecimal getDistanceKm() { return distanceKm; }
    public BigDecimal getEstimatedFare() { return estimatedFare; }
    public RideStatus getStatus() { return status; }
    public void assign(Driver driver) {
        if (status != RideStatus.REQUESTED) {
            throw new in.strikes.RideSharing.common.api.InvalidRideStateException("Ride cannot be assigned in " + status + " status");
        }
        this.driver = java.util.Objects.requireNonNull(driver);
        status = RideStatus.ASSIGNED;
    }
    public void cancel() {
        if (status != RideStatus.REQUESTED && status != RideStatus.ASSIGNED) {
            throw new in.strikes.RideSharing.common.api.InvalidRideStateException("Ride cannot be cancelled in " + status + " status");
        }
        status = RideStatus.CANCELLED;
    }

    public void complete() {
        if (status != RideStatus.ASSIGNED) {
            throw new in.strikes.RideSharing.common.api.InvalidRideStateException("Ride cannot be completed in " + status + " status");
        }
        status = RideStatus.COMPLETED;
    }
}
