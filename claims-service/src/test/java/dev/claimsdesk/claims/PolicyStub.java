package dev.claimsdesk.claims;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Stands in for the .NET policy service, with the same two demo policies. */
public final class PolicyStub {

    public enum State {
        /** Answers. */
        UP,
        /** Drops the connection without answering. */
        DOWN,
        /** Takes longer than the claims service waits. */
        HANGING
    }

    private record Policy(String number, String holder, String address, int excess, int coverLimit) {

        String json() {
            LocalDate today = LocalDate.now();
            return """
                    {"number":"%s","holder":"%s","address":"%s","startDate":"%s","endDate":"%s",\
                    "excess":%d.00,"coverLimit":%d.00}""".formatted(number, holder, address,
                    today.minusYears(1), today.plusYears(1), excess, coverLimit);
        }
    }

    private static final List<Policy> POLICIES = List.of(
            new Policy("HOME-1001", "amira", "12 Jasmine Street, Sample Town", 150, 10_000),
            new Policy("HOME-1002", "karim", "8 Olive Avenue, Sample Town", 300, 50_000));

    private final HttpServer server;
    private volatile State state = State.UP;

    private PolicyStub(HttpServer server) {
        this.server = server;
    }

    static PolicyStub start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            PolicyStub stub = new PolicyStub(server);
            server.createContext("/", stub::handle);
            // A thread for each request, so one that hangs does not hold up the others.
            server.setExecutor(Executors.newCachedThreadPool(task -> {
                Thread thread = new Thread(task, "policy-stub");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            return stub;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public void set(State state) {
        this.state = state;
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (state == State.HANGING) {
                sleep();
            }
            if (state != State.UP) {
                return;
            }
            String token = exchange.getRequestHeaders().getFirst("Authorization");
            if (!("Bearer " + IntegrationTest.SERVICE_TOKEN).equals(token)) {
                answer(exchange, 401, "");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getQuery();
            if (path.equals("/internal/policies")) {
                String holder = query.substring("holder=".length());
                answer(exchange, 200, "[" + String.join(",",
                        POLICIES.stream().filter(p -> p.holder().equals(holder)).map(Policy::json).toList()) + "]");
                return;
            }
            if (path.equals("/internal/payout-quote")) {
                var policy = POLICIES.stream().filter(p -> query.contains("policy=" + p.number())).findFirst();
                String amount = query.replaceAll(".*amount=([^&]*).*", "$1");
                answer(exchange, policy.isPresent() ? 200 : 404, policy.map(p ->
                        "{\"approved\":%s,\"excess\":%d.00,\"coverLimit\":%d.00,\"payable\":123.45}"
                                .formatted(amount, p.excess(), p.coverLimit())).orElse(""));
                return;
            }
            var one = POLICIES.stream().filter(p -> path.equals("/internal/policies/" + p.number())).findFirst();
            answer(exchange, one.isPresent() ? 200 : 404, one.map(Policy::json).orElse(""));
        }
    }

    private static void sleep() {
        try {
            Thread.sleep(6_000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }
}
