package in.strikes.RideSharing.ride.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record RideRequest(
        @NotNull @Positive Long customerId,
        @NotBlank @Size(max = 500) String pickup,
        @NotBlank @Size(max = 500) String destination,
        @NotNull @DecimalMin("0.01") @DecimalMax("10000.00") @Digits(integer = 5, fraction = 2) BigDecimal distanceKm) {
    public RideRequest {
        pickup = pickup == null ? null : pickup.strip();
        destination = destination == null ? null : destination.strip();
    }
}
