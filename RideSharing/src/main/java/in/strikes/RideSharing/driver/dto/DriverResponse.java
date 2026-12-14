package in.strikes.RideSharing.driver.dto;

import in.strikes.RideSharing.driver.Driver;
import in.strikes.RideSharing.driver.DriverAvailability;

public record DriverResponse(Long id, String name, String email, String phone,
                             String vehicleDescription, String vehicleRegistrationNumber,
                             DriverAvailability availability) {
    public static DriverResponse from(Driver driver) {
        return new DriverResponse(driver.getId(), driver.getName(), driver.getEmail(), driver.getPhone(),
                driver.getVehicleDescription(), driver.getVehicleRegistrationNumber(), driver.getAvailability());
    }
}
