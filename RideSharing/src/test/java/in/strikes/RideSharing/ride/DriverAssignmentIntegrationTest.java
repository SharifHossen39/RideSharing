package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.integration.PostgresIntegrationTestBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '700ms'")
class DriverAssignmentIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired DataSource dataSource;
    private final HttpClient client = HttpClient.newHttpClient();
    private long customer;
    private long driver;
    private UUID ride;

    @BeforeEach void setup() {
        db.update("DELETE FROM rides"); db.update("DELETE FROM drivers"); db.update("DELETE FROM customers");
        customer = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Owner','owner@example.com','1') RETURNING id", Long.class);
        driver = db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Ravi','driver@example.com','1','Car','ABC','AVAILABLE') RETURNING id", Long.class);
        ride = requestedRide();
    }

    @Test void assignsDriverAndRejectsRepeatedOrMissingRide() throws Exception {
        var result = assign(ride);
        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("\"status\":\"ASSIGNED\""));
        assertTrue(result.body().contains("\"name\":\"Ravi\""));
        assertEquals("BUSY", availability());
        assertEquals(driver, db.queryForObject("SELECT driver_id FROM rides WHERE reference = ?", Long.class, ride));
        assertEquals(409, assign(ride).statusCode());
        assertEquals(404, assign(UUID.randomUUID()).statusCode());
    }

    @Test void noDriverAndTerminalStateLeaveRecordsUnchanged() throws Exception {
        db.update("UPDATE drivers SET availability = 'BUSY' WHERE id = ?", driver);
        var noDriver = assign(ride);
        assertEquals(409, noDriver.statusCode());
        assertTrue(noDriver.body().contains("NO_AVAILABLE_DRIVER"));
        assertEquals("REQUESTED", status(ride));
        db.update("UPDATE rides SET status = 'CANCELLED' WHERE reference = ?", ride);
        assertEquals(409, assign(ride).statusCode());
        assertEquals("CANCELLED", status(ride));
        assertEquals("BUSY", availability());
    }

    @Test void twoRidesCannotReceiveOneDriver() throws Exception {
        UUID second = requestedRide();
        assertEquals(List.of(200, 409), race(ride, second));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM rides WHERE status = 'ASSIGNED' AND driver_id = ?", Integer.class, driver));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM rides WHERE status = 'REQUESTED' AND driver_id IS NULL", Integer.class));
        assertEquals("BUSY", availability());
    }

    @Test void oneRideCannotBeAssignedTwice() throws Exception {
        db.update("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Other','other@example.com','2','Car','XYZ','AVAILABLE')");
        assertEquals(List.of(200, 409), race(ride, ride));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM rides WHERE status = 'ASSIGNED'", Integer.class));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM drivers WHERE availability = 'BUSY'", Integer.class));
    }

    @Test void twoRidesCanUseTwoDifferentDrivers() throws Exception {
        db.update("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Other','other@example.com','2','Car','XYZ','AVAILABLE')");
        UUID second = requestedRide();
        assertEquals(List.of(200, 200), race(ride, second));
        assertEquals(2, db.queryForObject("SELECT count(DISTINCT driver_id) FROM rides WHERE status = 'ASSIGNED'", Integer.class));
        assertEquals(2, db.queryForObject("SELECT count(*) FROM drivers WHERE availability = 'BUSY'", Integer.class));
    }

    @Test void uniqueIndexConflictRollsBackDriverUpdate() throws Exception {
        UUID alreadyAssigned = requestedRide();
        db.update("UPDATE rides SET status = 'ASSIGNED', driver_id = ? WHERE reference = ?", driver, alreadyAssigned);
        var result = assign(ride);
        assertEquals(409, result.statusCode());
        assertEquals("REQUESTED", status(ride));
        assertEquals("AVAILABLE", availability());
    }

    @Test void lockedDriverTimeoutIsTransientAndLeavesStateUnchanged() throws Exception {
        try (var conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (var statement = conn.prepareStatement("SELECT id FROM drivers WHERE id = ? FOR UPDATE")) {
                statement.setLong(1, driver); statement.executeQuery();
                var result = assign(ride);
                assertEquals(503, result.statusCode());
                assertTrue(result.body().contains("TEMPORARY_FAILURE"));
            } finally { conn.rollback(); }
        }
        assertEquals("REQUESTED", status(ride));
        assertEquals("AVAILABLE", availability());
    }

    private UUID requestedRide() {
        UUID ref = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,'A','B',5,100,'REQUESTED')", ref, customer);
        return ref;
    }
    private List<Integer> race(UUID first, UUID second) throws Exception {
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> { ready.countDown(); start.await(); return assign(first).statusCode(); });
            var b = executor.submit(() -> { ready.countDown(); start.await(); return assign(second).statusCode(); });
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)).stream().sorted().toList();
        }
    }
    private String availability() { return db.queryForObject("SELECT availability FROM drivers WHERE id = ?", String.class, driver); }
    private String status(UUID ref) { return db.queryForObject("SELECT status FROM rides WHERE reference = ?", String.class, ref); }
    private HttpResponse<String> assign(UUID ref) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rides/" + ref + "/assign"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }
}
