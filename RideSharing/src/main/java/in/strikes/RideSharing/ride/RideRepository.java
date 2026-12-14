package in.strikes.RideSharing.ride;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface RideRepository extends JpaRepository<Ride, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Ride r where r.reference = :reference")
    Optional<Ride> findByReferenceForUpdate(@Param("reference") UUID reference);

    @Query("select r from Ride r join fetch r.customer left join fetch r.driver where r.customer.id = :customerId order by r.id")
    List<Ride> findHistory(@Param("customerId") long customerId);
}
