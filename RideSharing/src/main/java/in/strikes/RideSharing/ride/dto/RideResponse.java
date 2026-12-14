package in.strikes.RideSharing.ride.dto;

import in.strikes.RideSharing.driver.Driver;
import in.strikes.RideSharing.ride.Ride;
import in.strikes.RideSharing.ride.RideStatus;
import java.math.BigDecimal;
import java.util.UUID;

public record RideResponse(UUID reference, Long customerId, String pickup, String destination,
                           BigDecimal distanceKm, BigDecimal estimatedFare, RideStatus status, DriverInfo driver) {
    public record DriverInfo(Long id, String name, String vehicleDescription, String vehicleRegistrationNumber) { }
    public static RideResponse from(Ride ride) {
        Driver d = ride.getDriver();
        DriverInfo info = d == null ? null : new DriverInfo(d.getId(), d.getName(), d.getVehicleDescription(), d.getVehicleRegistrationNumber());
        return new RideResponse(ride.getReference(), ride.getCustomer().getId(), ride.getPickup(), ride.getDestination(),
                ride.getDistanceKm(), ride.getEstimatedFare(), ride.getStatus(), info);
    }
}
