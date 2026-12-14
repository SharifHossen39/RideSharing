package in.strikes.RideSharing.ride;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RideReferenceGenerator {
    public UUID next() { return UUID.randomUUID(); }
}
