package com.julnow.auth.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.sun.net.httpserver.HttpServer;

// Against a small local server, so the real path and headers are checked
@ExtendWith(OutputCaptureExtension.class)
class ListingClientTest {

    private static final String SECRET = "client-test-secret-with-more-than-32-bytes";

    private final List<String> calls = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private int status = 200;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret")));
            byte[] body = "{\"changed\":1}".getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsPauseAndReinstateWithTheSecret() {
        assertEquals(ListingCallResult.OK, client().pause(12L));
        assertEquals(ListingCallResult.OK, client().reinstate(12L));
        assertEquals(List.of("POST /internal/owners/12/listings/pause true",
                "POST /internal/owners/12/listings/reinstate true"), calls);
    }

    @Test
    void errorsNeverThrowOrLogTheSecret(CapturedOutput output) {
        for (int error : new int[] {403, 404, 500, 503}) {
            status = error;
            assertEquals(error == 503 ? ListingCallResult.NO_ANSWER : ListingCallResult.FAILED, client().pause(12L));
        }
        ListingClient client = client();
        server.stop(0);
        assertEquals(ListingCallResult.NO_ANSWER, client.reinstate(12L));

        assertTrue(output.getAll().contains("listings of owner 12"));
        assertFalse(output.getAll().contains(SECRET));
    }

    @Test
    void shortSecretStopsTheStart() {
        assertThrows(IllegalStateException.class, () -> new ListingClient("http://localhost:1", "short"));
    }

    private ListingClient client() {
        return new ListingClient("http://localhost:" + server.getAddress().getPort(), SECRET);
    }
}
