package in.strikes.RideSharing.ride.dto;

import java.math.BigDecimal;

public record RideSummaryResponse(long totalRides, long completedRides, long cancelledRides, BigDecimal totalRevenue) { }
