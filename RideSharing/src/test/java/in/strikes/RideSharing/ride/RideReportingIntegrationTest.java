package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.integration.PostgresIntegrationTestBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"ridesharing.fare.base-fare=500.00", "ridesharing.fare.per-km-rate=20.00"})
class RideReportingIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    private final HttpClient client = HttpClient.newHttpClient();
    private long customer, other, driver;

    @BeforeEach void setup() {
        db.update("DELETE FROM rides"); db.update("DELETE FROM drivers"); db.update("DELETE FROM customers");
        customer = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Asha','asha@example.com','1') RETURNING id", Long.class);
        other = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Other','other@example.com','2') RETURNING id", Long.class);
        driver = db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Ravi','ravi@example.com','3','Sedan','ABC','BUSY') RETURNING id", Long.class);
    }

    @Test void emptyHistoryUnknownCustomerAndEmptySummary() throws Exception {
        assertEquals("[]", get("/api/customers/" + customer + "/rides").body());
        assertEquals(404, get("/api/customers/999999999/rides").statusCode());
        assertEquals(400, get("/api/customers/0/rides").statusCode());
        var summary = get("/api/rides/summary");
        assertEquals(200, summary.statusCode());
        assertTrue(summary.body().contains("\"totalRides\":0"));
        assertTrue(summary.body().contains("\"completedRides\":0"));
        assertTrue(summary.body().contains("\"cancelledRides\":0"));
        assertTrue(summary.body().matches(".*\\\"totalRevenue\\\":0(?:\\.0+)?(?:[,}]).*"));
    }

    @Test void historyContainsOnlyCustomersRidesAndHistoricalDriver() throws Exception {
        UUID requested = ride(customer, null, "REQUESTED", "11.00", "Requested pickup");
        UUID assigned = ride(customer, driver, "ASSIGNED", "22.00", "Assigned pickup");
        UUID completed = ride(customer, driver, "COMPLETED", "100.25", "Completed pickup");
        UUID cancelled = ride(customer, driver, "CANCELLED", "33.00", "Cancelled pickup");
        UUID unassignedCancel = ride(customer, null, "CANCELLED", "44.00", "Unassigned pickup");
        UUID foreign = ride(other, null, "REQUESTED", "55.00", "Foreign pickup");
        var response = get("/api/customers/" + customer + "/rides");
        assertEquals(200, response.statusCode());
        for (UUID ref : new UUID[]{requested, assigned, completed, cancelled, unassignedCancel}) assertTrue(response.body().contains(ref.toString()));
        assertFalse(response.body().contains(foreign.toString()));
        assertTrue(response.body().contains("\"pickup\":\"Completed pickup\""));
        assertTrue(response.body().contains("\"destination\":\"Destination\""));
        assertTrue(response.body().contains("\"estimatedFare\":100.25"));
        assertTrue(response.body().contains("\"status\":\"COMPLETED\""));
        assertTrue(response.body().contains("\"driver\":null"));
        assertTrue(response.body().contains("\"name\":\"Ravi\""));
        assertTrue(response.body().contains("\"vehicleRegistrationNumber\":\"ABC\""));
        assertFalse(response.body().contains("ravi@example.com"));
    }

    @Test void summarySumsOnlyStoredCompletedFaresWithDifferentCurrentSettings() throws Exception {
        UUID old = ride(customer, driver, "COMPLETED", "100.25", "Old fare");
        ride(other, driver, "COMPLETED", "50.00", "Another fare");
        ride(customer, driver, "ASSIGNED", "900.00", "Assigned");
        ride(customer, null, "REQUESTED", "700.00", "Requested");
        ride(customer, driver, "CANCELLED", "800.00", "Cancelled");
        var newRide = postRide("{\"customerId\":" + customer + ",\"pickup\":\"New\",\"destination\":\"Destination\",\"distanceKm\":5.00}");
        assertEquals(201, newRide.statusCode());
        assertTrue(newRide.body().contains("\"estimatedFare\":600.00"));
        assertEquals(0, db.queryForObject("SELECT estimated_fare FROM rides WHERE reference = ?", java.math.BigDecimal.class, old).compareTo(new java.math.BigDecimal("100.25")));
        var response = get("/api/rides/summary");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"totalRides\":6"));
        assertTrue(response.body().contains("\"completedRides\":2"));
        assertTrue(response.body().contains("\"cancelledRides\":1"));
        assertTrue(response.body().contains("\"totalRevenue\":150.25"));
    }

    private UUID ride(long owner, Long driverId, String status, String fare, String pickup) {
        UUID ref = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,driver_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,?,?,'Destination',5,?::numeric,?)", ref, owner, driverId, pickup, fare, status);
        return ref;
    }
    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> postRide(String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rides"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
