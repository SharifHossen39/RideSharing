package in.strikes.RideSharing.driver;

import in.strikes.RideSharing.driver.dto.DriverRequest;
import in.strikes.RideSharing.driver.dto.DriverResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/drivers")
public class DriverController {
    private final DriverService service;
    public DriverController(DriverService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DriverResponse register(@Valid @RequestBody DriverRequest request) {
        return DriverResponse.from(service.register(request));
    }
}
