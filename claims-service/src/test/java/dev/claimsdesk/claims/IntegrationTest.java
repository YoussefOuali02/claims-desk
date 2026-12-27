package dev.claimsdesk.claims;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs the whole service on a random port against a real PostgreSQL and Kafka in containers. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    protected static final String PASSWORD = "test-only-password";
    protected static final String SERVICE_TOKEN = "test-only-service-token";

    // Started once and shared by every test class; Testcontainers removes it when the JVM exits.
    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.2");

    protected static final PolicyStub POLICIES = PolicyStub.start();

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("app.policy-url", POLICIES::url);
        registry.add("app.demo-password", () -> PASSWORD);
        registry.add("app.service-token", () -> SERVICE_TOKEN);
        registry.add("app.upload-dir", () -> "target/test-uploads");
    }

    @LocalServerPort
    protected int port;

    /** A browser-like client with its own cookies, not signed in. */
    protected ApiClient anonymous() {
        return new ApiClient(port);
    }

    protected ApiClient signedIn(String username) {
        ApiClient client = anonymous();
        ApiClient.Reply reply = client.login(username, PASSWORD);
        if (reply.status() != 200) {
            throw new AssertionError("Login as " + username + " failed with " + reply.status());
        }
        return client;
    }
}
