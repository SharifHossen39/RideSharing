package in.strikes.RideSharing.integration;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class SchemaIntegrationTest extends PostgresIntegrationTestBase {
    @Autowired JdbcTemplate db;
    @Autowired Flyway flyway;

    @BeforeEach void cleanRows() {
        db.update("DELETE FROM rides");
        db.update("DELETE FROM drivers");
        db.update("DELETE FROM customers");
    }

    @Test void migrationIsIdempotentAndIndexesExist() {
        customer("retained@example.com");
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(1, db.queryForObject("SELECT count(*) FROM customers WHERE email = 'retained@example.com'", Integer.class));
        for (String index : new String[]{"rides_customer_id_id_idx", "drivers_availability_id_idx", "rides_one_assigned_driver_idx"}) {
            assertEquals(1, db.queryForObject("SELECT count(*) FROM pg_indexes WHERE schemaname = current_schema() AND indexname = ?", Integer.class, index));
        }
        assertEquals(1, db.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class));
    }

    @Test void enforcesIdentityAndTextConstraints() {
        customer("one@example.com");
        assertThrows(DataIntegrityViolationException.class, () -> customer("one@example.com"));
        assertThrows(DataIntegrityViolationException.class, () -> customer(" One@example.com "));
        assertThrows(DataIntegrityViolationException.class, () -> db.update("INSERT INTO customers(name,email,phone) VALUES ('  ', 'two@example.com', '1')"));
        driver("one@example.com", "AVAILABLE");
        assertThrows(DataIntegrityViolationException.class, () -> driver("one@example.com", "AVAILABLE"));
        assertThrows(DataIntegrityViolationException.class, () -> driver("other@example.com", "OFFLINE"));
    }

    @Test void enforcesRideConstraintsAndAllowsHistoricalDriver() {
        long customer = customer("one@example.com");
        long driver = driver("driver@example.com", "AVAILABLE");
        UUID ref = UUID.randomUUID();
        ride(ref, customer, driver, "ASSIGNED", "5.00", "100.00");
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, driver, "ASSIGNED", "5.00", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(ref, customer, null, "REQUESTED", "5.00", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, null, "ASSIGNED", "5.00", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, driver, "REQUESTED", "5.00", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, null, "UNKNOWN", "5.00", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, null, "REQUESTED", "0", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, null, "REQUESTED", "10000.01", "100.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), customer, null, "REQUESTED", "5.00", "-1.00"));
        assertThrows(DataIntegrityViolationException.class, () -> ride(UUID.randomUUID(), -1, null, "REQUESTED", "5.00", "100.00"));
        ride(UUID.randomUUID(), customer, driver, "COMPLETED", "5.00", "100.00");
        ride(UUID.randomUUID(), customer, driver, "CANCELLED", "5.00", "100.00");
        ride(UUID.randomUUID(), customer, null, "CANCELLED", "5.00", "100.00");
    }

    private long customer(String email) {
        return db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Name', ?, '1') RETURNING id", Long.class, email);
    }
    private long driver(String email, String availability) {
        return db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Name', ?, '1', 'Car', 'ABC', ?) RETURNING id", Long.class, email, availability);
    }
    private void ride(UUID ref, long customer, Long driver, String status, String distance, String fare) {
        db.update("INSERT INTO rides(reference,customer_id,driver_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,?,'A','B',?::numeric,?::numeric,?)", ref, customer, driver, distance, fare, status);
    }
}
