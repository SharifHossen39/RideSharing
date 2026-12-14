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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RideTerminalIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    private final HttpClient client = HttpClient.newHttpClient();
    private long owner, other, driver;
    private UUID ride;

    @BeforeEach void setup() {
        db.update("DELETE FROM rides"); db.update("DELETE FROM drivers"); db.update("DELETE FROM customers");
        owner = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Owner','owner@example.com','1') RETURNING id", Long.class);
        other = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Other','other@example.com','1') RETURNING id", Long.class);
        driver = db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Ravi','driver@example.com','1','Car','ABC','BUSY') RETURNING id", Long.class);
        ride = newRide("ASSIGNED", driver);
    }

    @Test void completesAssignedRideAndRetainsDriver() throws Exception {
        var result = action(ride, "complete", null);
        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("\"status\":\"COMPLETED\""));
        assertTrue(result.body().contains("\"name\":\"Ravi\""));
        assertState("COMPLETED", "AVAILABLE");
        assertEquals(409, action(ride, "complete", null).statusCode());
        assertEquals(409, action(ride, "cancel", owner).statusCode());
    }

    @Test void ownerCancelsAssignedRideAndRetainsDriver() throws Exception {
        assertEquals(403, action(ride, "cancel", other).statusCode());
        assertState("ASSIGNED", "BUSY");
        var result = action(ride, "cancel", owner);
        assertEquals(200, result.statusCode());
        assertTrue(result.body().contains("\"status\":\"CANCELLED\""));
        assertTrue(result.body().contains("\"name\":\"Ravi\""));
        assertState("CANCELLED", "AVAILABLE");
        assertEquals(409, action(ride, "cancel", owner).statusCode());
        assertEquals(409, action(ride, "complete", null).statusCode());
    }

    @Test void completionRejectsRequestedAndUnknownRides() throws Exception {
        UUID requested = newRide("REQUESTED", null);
        assertEquals(409, action(requested, "complete", null).statusCode());
        assertEquals(404, action(UUID.randomUUID(), "complete", null).statusCode());
        assertEquals("REQUESTED", status(requested));
        assertState("ASSIGNED", "BUSY");
    }

    @Test void completionRacingCancellationHasOneWinnerAndStaleRetryCannotReleaseAgain() throws Exception {
        assertEquals(List.of(200, 409), race("complete", "cancel"));
        String terminal = status(ride);
        assertTrue(List.of("COMPLETED", "CANCELLED").contains(terminal));
        assertState(terminal, "AVAILABLE");
        UUID next = newRide("REQUESTED", null);
        assertEquals(200, action(next, "assign", null).statusCode());
        assertEquals(409, action(ride, "complete", null).statusCode());
        assertEquals(409, action(ride, "cancel", owner).statusCode());
        assertEquals("BUSY", availability());
        assertEquals("ASSIGNED", status(next));
    }

    @Test void assignmentRacingCancellationLeavesNoBusyDriverOnCancelledRide() throws Exception {
        db.update("UPDATE rides SET status = 'CANCELLED' WHERE reference = ?", ride);
        db.update("UPDATE drivers SET availability = 'AVAILABLE' WHERE id = ?", driver);
        ride = newRide("REQUESTED", null);
        List<Integer> statuses = race("assign", "cancel");
        assertTrue(statuses.equals(List.of(200, 200)) || statuses.equals(List.of(200, 409)), statuses.toString());
        assertEquals("CANCELLED", status(ride));
        assertEquals("AVAILABLE", availability());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM rides WHERE status = 'ASSIGNED' AND driver_id = ?", Integer.class, driver));
    }

    private List<Integer> race(String first, String second) throws Exception {
        var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> { ready.countDown(); start.await(); return action(ride, first, first.equals("cancel") ? owner : null).statusCode(); });
            var b = executor.submit(() -> { ready.countDown(); start.await(); return action(ride, second, second.equals("cancel") ? owner : null).statusCode(); });
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)).stream().sorted().toList();
        }
    }
    private UUID newRide(String status, Long driverId) {
        UUID ref = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,driver_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,?,'A','B',5,100,?)", ref, owner, driverId, status);
        return ref;
    }
    private void assertState(String status, String availability) {
        assertEquals(status, status(ride)); assertEquals(availability, availability());
        assertEquals(driver, db.queryForObject("SELECT driver_id FROM rides WHERE reference = ?", Long.class, ride));
    }
    private String status(UUID ref) { return db.queryForObject("SELECT status FROM rides WHERE reference = ?", String.class, ref); }
    private String availability() { return db.queryForObject("SELECT availability FROM drivers WHERE id = ?", String.class, driver); }
    private HttpResponse<String> action(UUID ref, String action, Long customer) throws Exception {
        String body = customer == null ? "" : "{\"customerId\":" + customer + "}";
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rides/" + ref + "/" + action))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
