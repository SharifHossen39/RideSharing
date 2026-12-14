package in.strikes.RideSharing.customer;

import in.strikes.RideSharing.integration.PostgresIntegrationTestBase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
class CustomerApiIntegrationTest extends PostgresIntegrationTestBase {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach void clean() { db.update("DELETE FROM rides"); db.update("DELETE FROM customers"); }

    @Test void registersAndRetrievesNormalizedCustomer() throws Exception {
        var created = post("{\"name\":\" Asha \" ,\"email\":\" ASHA@Example.com \",\"phone\":\" 123 \"}");
        assertEquals(201, created.statusCode());
        assertTrue(created.body().contains("\"email\":\"asha@example.com\""));
        String location = created.headers().firstValue("Location").orElseThrow();
        var response = client.send(HttpRequest.newBuilder(URI.create(location.startsWith("http") ? location : base() + location)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"name\":\"Asha\""));
        assertTrue(response.body().contains("\"phone\":\"123\""));
    }

    @Test void rejectsInvalidAndMissingCustomers() throws Exception {
        var invalid = post("{\"name\":\" \",\"email\":\"invalid\",\"phone\":\"\"}");
        assertEquals(400, invalid.statusCode());
        assertTrue(invalid.body().contains("\"fieldErrors\""));
        var missing = client.send(HttpRequest.newBuilder(URI.create(base()+"/api/customers/99999999")).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("\"code\""));
        assertEquals(400, post("{").statusCode());
    }

    @Test void concurrentNormalizedEmailsCreateOnlyOneCustomer() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> { ready.countDown(); start.await(); return post("{\"name\":\"A\",\"email\":\" User@Example.com \",\"phone\":\"1\"}"); });
            var two = executor.submit(() -> { ready.countDown(); start.await(); return post("{\"name\":\"B\",\"email\":\"user@example.com\",\"phone\":\"2\"}"); });
            assertTrue(ready.await(10, TimeUnit.SECONDS)); start.countDown();
            var statuses = java.util.Set.of(one.get(20, TimeUnit.SECONDS).statusCode(), two.get(20, TimeUnit.SECONDS).statusCode());
            assertEquals(java.util.Set.of(201, 409), statuses);
            assertEquals(1, db.queryForObject("SELECT count(*) FROM customers WHERE email = 'user@example.com'", Integer.class));
        }
    }

    private String base() { return "http://localhost:" + port; }
    private HttpResponse<String> post(String json) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base()+"/api/customers")).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
