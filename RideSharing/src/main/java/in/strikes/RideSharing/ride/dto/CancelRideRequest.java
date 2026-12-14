package in.strikes.RideSharing.ride.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CancelRideRequest(@NotNull @Positive Long customerId) { }
