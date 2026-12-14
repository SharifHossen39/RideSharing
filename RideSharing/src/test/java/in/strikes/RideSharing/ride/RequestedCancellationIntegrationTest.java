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
class RequestedCancellationIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    private final HttpClient client = HttpClient.newHttpClient();
    private long owner;
    private long other;
    private UUID reference;

    @BeforeEach void setup() {
        db.update("DELETE FROM rides");
        db.update("DELETE FROM drivers");
        db.update("DELETE FROM customers");
        owner = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Owner','owner@example.com','1') RETURNING id", Long.class);
        other = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Other','other@example.com','2') RETURNING id", Long.class);
        db.update("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Driver','driver@example.com','1','Car','ABC','AVAILABLE')");
        reference = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,'A','B',5,100,'REQUESTED')", reference, owner);
    }

    @Test void ownerCancelsAndRepeatedCancellationConflicts() throws Exception {
        var response = cancel(reference.toString(), "{\"customerId\":" + owner + "}");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"CANCELLED\""));
        assertTrue(response.body().contains("\"driver\":null"));
        assertEquals("CANCELLED", state());
        assertEquals("AVAILABLE", db.queryForObject("SELECT availability FROM drivers", String.class));
        assertEquals(409, cancel(reference.toString(), "{\"customerId\":" + owner + "}").statusCode());
    }

    @Test void invalidRequestsAndWrongOwnerDoNotChangeRide() throws Exception {
        assertEquals(403, cancel(reference.toString(), "{\"customerId\":" + other + "}").statusCode());
        assertEquals(404, cancel(reference.toString(), "{\"customerId\":999999999}").statusCode());
        assertEquals(404, cancel(UUID.randomUUID().toString(), "{\"customerId\":" + owner + "}").statusCode());
        assertEquals(400, cancel("not-a-uuid", "{\"customerId\":" + owner + "}").statusCode());
        assertEquals(400, cancel(reference.toString(), "{\"customerId\":0}").statusCode());
        assertEquals(400, cancel(reference.toString(), "{}").statusCode());
        assertEquals("REQUESTED", state());
        assertEquals("AVAILABLE", db.queryForObject("SELECT availability FROM drivers", String.class));
    }

    @Test void onlyOneConcurrentCancellationSucceeds() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> { ready.countDown(); start.await(); return cancel(reference.toString(), "{\"customerId\":" + owner + "}"); });
            var second = executor.submit(() -> { ready.countDown(); start.await(); return cancel(reference.toString(), "{\"customerId\":" + owner + "}"); });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            assertEquals(List.of(200, 409), List.of(first.get(20, TimeUnit.SECONDS).statusCode(), second.get(20, TimeUnit.SECONDS).statusCode()).stream().sorted().toList());
        }
        assertEquals("CANCELLED", state());
        assertEquals("AVAILABLE", db.queryForObject("SELECT availability FROM drivers", String.class));
    }

    @Test void completedAndAssignedRidesAreNotChangedInThisStory() throws Exception {
        long driver = db.queryForObject("SELECT id FROM drivers", Long.class);
        db.update("UPDATE drivers SET availability = 'BUSY' WHERE id = ?", driver);
        db.update("UPDATE rides SET status = 'ASSIGNED', driver_id = ? WHERE reference = ?", driver, reference);
        assertEquals(409, cancel(reference.toString(), "{\"customerId\":" + owner + "}").statusCode());
        assertEquals("ASSIGNED", state());
        assertEquals("BUSY", db.queryForObject("SELECT availability FROM drivers WHERE id = ?", String.class, driver));
        db.update("UPDATE rides SET status = 'COMPLETED' WHERE reference = ?", reference);
        assertEquals(409, cancel(reference.toString(), "{\"customerId\":" + owner + "}").statusCode());
        assertEquals("COMPLETED", state());
    }

    private String state() { return db.queryForObject("SELECT status FROM rides WHERE reference = ?", String.class, reference); }
    private HttpResponse<String> cancel(String ref, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rides/" + ref + "/cancel"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
