package in.strikes.RideSharing.driver;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DriverRepository extends JpaRepository<Driver, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Driver d where d.id = :id")
    Optional<Driver> findByIdForUpdate(@Param("id") long id);

    @Query(value = "SELECT * FROM drivers WHERE availability = 'AVAILABLE' ORDER BY id LIMIT 1 FOR UPDATE", nativeQuery = true)
    Optional<Driver> findFirstAvailableForUpdate();
}
