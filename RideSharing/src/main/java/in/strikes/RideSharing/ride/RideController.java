package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.ride.dto.RideRequest;
import in.strikes.RideSharing.ride.dto.RideResponse;
import in.strikes.RideSharing.ride.dto.CancelRideRequest;
import in.strikes.RideSharing.ride.dto.RideSummaryResponse;
import jakarta.validation.Valid;
import java.util.UUID;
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

    @PostMapping("/{reference}/cancel")
    public RideResponse cancel(@PathVariable UUID reference, @Valid @RequestBody CancelRideRequest request) {
        return rides.cancel(reference, request.customerId());
    }

    @PostMapping("/{reference}/assign")
    public RideResponse assign(@PathVariable UUID reference) { return rides.assign(reference); }

    @PostMapping("/{reference}/complete")
    public RideResponse complete(@PathVariable UUID reference) { return rides.complete(reference); }

    @GetMapping("/summary")
    public RideSummaryResponse summary() { return rides.summary(); }
}
