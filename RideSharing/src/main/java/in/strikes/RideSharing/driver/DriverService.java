package in.strikes.RideSharing.driver;

import in.strikes.RideSharing.driver.dto.DriverRequest;
import org.springframework.stereotype.Service;

@Service
public class DriverService {
    private final DriverRepository drivers;
    public DriverService(DriverRepository drivers) { this.drivers = drivers; }

    public Driver register(DriverRequest request) {
        return drivers.saveAndFlush(new Driver(request.name(), request.email(), request.phone(),
                request.vehicleDescription(), request.vehicleRegistrationNumber()));
    }
}
