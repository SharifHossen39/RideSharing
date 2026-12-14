package in.strikes.RideSharing.driver;

import in.strikes.RideSharing.integration.PostgresIntegrationTestBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DriverApiIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired DriverRepository drivers;
    @Autowired TransactionTemplate transactions;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach void clean() {
        db.update("DELETE FROM rides");
        db.update("DELETE FROM drivers");
        db.update("DELETE FROM customers");
    }

    @Test void registersAvailableDriverAndAllowsCustomerWithSameEmail() throws Exception {
        db.update("INSERT INTO customers(name,email,phone) VALUES ('Customer','driver@example.com','123')");
        var result = post("{\"name\":\" Ravi \",\"email\":\" DRIVER@EXAMPLE.COM \",\"phone\":\" 456 \",\"vehicleDescription\":\" Blue sedan \",\"vehicleRegistrationNumber\":\" ABC-123 \"}");
        assertEquals(201, result.statusCode());
        assertTrue(result.body().contains("\"id\":"));
        assertTrue(result.body().contains("\"name\":\"Ravi\""));
        assertTrue(result.body().contains("\"email\":\"driver@example.com\""));
        assertTrue(result.body().contains("\"phone\":\"456\""));
        assertTrue(result.body().contains("\"vehicleDescription\":\"Blue sedan\""));
        assertTrue(result.body().contains("\"vehicleRegistrationNumber\":\"ABC-123\""));
        assertTrue(result.body().contains("\"availability\":\"AVAILABLE\""));
        assertEquals("AVAILABLE", db.queryForObject("SELECT availability FROM drivers WHERE email = 'driver@example.com'", String.class));
    }

    @Test void rejectsMissingVehicleDetailsAndInvalidContactData() throws Exception {
        var result = post("{\"name\":\" \",\"email\":\"bad\",\"phone\":\"\",\"vehicleDescription\":\" \",\"vehicleRegistrationNumber\":null}");
        assertEquals(400, result.statusCode());
        assertTrue(result.body().contains("\"fieldErrors\""));
        assertTrue(result.body().contains("vehicleDescription"));
        assertTrue(result.body().contains("vehicleRegistrationNumber"));
        assertEquals(0, db.queryForObject("SELECT count(*) FROM drivers", Integer.class));
    }

    @Test void duplicateNormalizedEmailReturnsConflictUnderConcurrency() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> { ready.countDown(); start.await(); return post(driverJson(" Driver@Example.com ")); });
            var two = executor.submit(() -> { ready.countDown(); start.await(); return post(driverJson("driver@example.com")); });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            var responses = List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
            assertEquals(List.of(201, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
            var conflict = responses.stream().filter(response -> response.statusCode() == 409).findFirst().orElseThrow();
            assertTrue(conflict.body().contains("\"code\":\"DUPLICATE_EMAIL\""));
            assertTrue(conflict.body().contains("\"fieldErrors\":[]"));
            assertEquals(1, db.queryForObject("SELECT count(*) FROM drivers WHERE email = 'driver@example.com'", Integer.class));
        }
    }

    @Test void lockedQueriesSelectTheLowestAvailableDriver() {
        long busyId = db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Busy','busy@example.com','1','Car','B','BUSY') RETURNING id", Long.class);
        long firstId = db.queryForObject("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('First','first@example.com','1','Car','F','AVAILABLE') RETURNING id", Long.class);
        db.update("INSERT INTO drivers(name,email,phone,vehicle_description,vehicle_registration_number,availability) VALUES ('Second','second@example.com','1','Car','S','AVAILABLE')");
        transactions.executeWithoutResult(status -> {
            assertEquals(firstId, drivers.findFirstAvailableForUpdate().orElseThrow().getId());
            assertEquals(busyId, drivers.findByIdForUpdate(busyId).orElseThrow().getId());
            assertTrue(drivers.findByIdForUpdate(-1).isEmpty());
        });
    }

    private String driverJson(String email) {
        return "{\"name\":\"Ravi\",\"email\":\"" + email + "\",\"phone\":\"456\",\"vehicleDescription\":\"Car\",\"vehicleRegistrationNumber\":\"ABC\"}";
    }
    private HttpResponse<String> post(String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/drivers"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
