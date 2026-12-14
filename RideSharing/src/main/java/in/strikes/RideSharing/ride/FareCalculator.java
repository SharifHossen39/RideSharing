package in.strikes.RideSharing.ride;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(FareProperties.class)
public class FareCalculator {
    private static final BigDecimal MAX_FARE = new BigDecimal("9999999999.99");
    private final FareProperties properties;
    public FareCalculator(FareProperties properties) { this.properties = properties; }

    public BigDecimal calculate(BigDecimal distanceKm) {
        BigDecimal fare = properties.baseFare().add(distanceKm.multiply(properties.perKmRate())).setScale(2, RoundingMode.HALF_UP);
        if (fare.signum() < 0 || fare.compareTo(MAX_FARE) > 0) throw new IllegalArgumentException("Fare out of range");
        return fare;
    }
}
