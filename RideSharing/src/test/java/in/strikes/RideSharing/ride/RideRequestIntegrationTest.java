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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RideRequestIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @MockitoSpyBean RideReferenceGenerator references;
    private final HttpClient client = HttpClient.newHttpClient();
    private long customerId;

    @BeforeEach void setup() {
        db.update("DELETE FROM rides");
        db.update("DELETE FROM drivers");
        db.update("DELETE FROM customers");
        customerId = db.queryForObject("INSERT INTO customers(name,email,phone) VALUES ('Asha','asha@example.com','123') RETURNING id", Long.class);
        db.update("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Ravi','ravi@example.com','1','Car','ABC','AVAILABLE')");
    }

    @Test void createsRequestedRideWithoutAssigningDriver() throws Exception {
        var response = post(json(customerId, "5.00", "A", "B"));
        assertEquals(201, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"REQUESTED\""));
        assertTrue(response.body().contains("\"estimatedFare\":100.00"));
        assertTrue(response.body().contains("\"driver\":null"));
        assertEquals("AVAILABLE", db.queryForObject("SELECT availability FROM drivers", String.class));
        assertEquals(1, db.queryForObject("SELECT count(*) FROM rides WHERE customer_id = ? AND status = 'REQUESTED' AND driver_id IS NULL AND estimated_fare = 100.00", Integer.class, customerId));
        assertEquals(201, post(json(customerId, "5.00", "A", "B")).statusCode());
        assertEquals(2, db.queryForObject("SELECT count(DISTINCT reference) FROM rides", Integer.class));
    }

    @Test void rejectsUnknownCustomerAndInvalidInput() throws Exception {
        assertEquals(404, post(json(99999999, "5.00", "A", "B")).statusCode());
        assertEquals(400, post(json(customerId, "0", "A", "B")).statusCode());
        assertEquals(400, post(json(customerId, "-1", "A", "B")).statusCode());
        assertEquals(400, post(json(customerId, "5.001", "A", "B")).statusCode());
        assertEquals(400, post(json(customerId, "10000.01", "A", "B")).statusCode());
        assertEquals(400, post(json(customerId, "5", " ", "B")).statusCode());
        assertEquals(400, post("{\"customerId\":" + customerId + ",\"pickup\":\"A\",\"destination\":\"B\"}").statusCode());
        assertEquals(0, db.queryForObject("SELECT count(*) FROM rides", Integer.class));
    }

    @Test void retriesReferenceCollisionInANewTransaction() throws Exception {
        UUID taken = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,'A','B',5,100,'REQUESTED')", taken, customerId);
        doReturn(taken, next).when(references).next();
        var response = post(json(customerId, "5.00", "A", "B"));
        assertEquals(201, response.statusCode());
        assertTrue(response.body().contains(next.toString()));
        verify(references, times(2)).next();
        assertEquals(2, db.queryForObject("SELECT count(*) FROM rides", Integer.class));
    }

    @Test void stopsAfterThreeReferenceCollisions() throws Exception {
        UUID taken = UUID.randomUUID();
        db.update("INSERT INTO rides(reference,customer_id,pickup,destination,distance_km,estimated_fare,status) VALUES (?,?,'A','B',5,100,'REQUESTED')", taken, customerId);
        doReturn(taken).when(references).next();
        assertEquals(500, post(json(customerId, "5.00", "A", "B")).statusCode());
        verify(references, times(3)).next();
        assertEquals(1, db.queryForObject("SELECT count(*) FROM rides", Integer.class));
    }

    private String json(long id, String distance, String pickup, String destination) {
        return "{\"customerId\":" + id + ",\"pickup\":\"" + pickup + "\",\"destination\":\"" + destination + "\",\"distanceKm\":" + distance + "}";
    }
    private HttpResponse<String> post(String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rides"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
