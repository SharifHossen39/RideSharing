package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.ride.dto.RideRequest;
import in.strikes.RideSharing.ride.dto.RideResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rides")
public class RideController {
    private final RideService rides;
    public RideController(RideService rides) { this.rides = rides; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RideResponse request(@Valid @RequestBody RideRequest request) { return rides.request(request); }
}
