/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import jakarta.ws.rs.WebApplicationException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OranguServiceTest {
    @Test
    void invalidConfigurationDoesNotLeakUserOrGlobalAdmission() {
        OranguService service = new OranguService();
        service.endpoint = Optional.of("invalid://endpoint");
        service.mapper = JsonMapper.builder().build();
        service.apiKey = Optional.empty();
        service.model = Optional.empty();
        // Exercise both the same account repeatedly and more accounts than the global cap.
        try {
            for (long id = 1; id <= 10; id++) {
                for (long account : new long[] { 1, id }) {
                    WebApplicationException failure = Assertions.assertThrows(WebApplicationException.class,
                            () -> service.complete(account, List.of(new OranguService.Turn("user", "Help"))));
                    Assertions.assertEquals(503, failure.getResponse().getStatus());
                    Assertions.assertEquals("orangu assistance is unavailable, please try again later",
                            failure.getMessage());
                }
            }
        } finally {
            service.stop();
        }
    }

    @Test
    void stalledResponseBodyTimesOutAndReleasesAdmissionSlots() throws Exception {
        OranguService service = new OranguService();
        List<Socket> openSockets = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger stalledConnections = new AtomicInteger();
        try (ServerSocket server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))) {
            Thread acceptLoop = Thread.ofVirtual().start(() -> {
                while (!server.isClosed()) {
                    try {
                        Socket socket = server.accept();
                        openSockets.add(socket);
                        Thread.ofVirtual().start(() -> {
                            try {
                                // Drain request headers then send partial response body and stall without EOF.
                                byte[] buf = new byte[1024];
                                int read = socket.getInputStream().read(buf);
                                if (read > 0) {
                                    stalledConnections.incrementAndGet();
                                    socket.getOutputStream()
                                            .write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                                                    + "Content-Length: 200\r\n\r\n{\"choices\":[{\"message\":")
                                                            .getBytes(StandardCharsets.UTF_8));
                                    socket.getOutputStream().flush();
                                    // Keep socket open until peer closes on cancellation or test tears down.
                                    while (socket.getInputStream().read() != -1) {
                                        // wait for remote close
                                    }
                                }
                            } catch (IOException ignored) {
                            }
                        });
                    } catch (IOException ignored) {
                        break;
                    }
                }
            });

            service.endpoint = Optional.of("http://127.0.0.1:" + server.getLocalPort() + "/v1");
            service.mapper = JsonMapper.builder().build();
            service.apiKey = Optional.empty();
            service.model = Optional.empty();
            service.requestTimeout = Duration.ofMillis(200);

            try {
                // Exhaust all 8 slots with stalled response bodies; all 8 must time out and clean up.
                List<CompletableFuture<String>> stalled = new ArrayList<>();
                for (long userId = 1; userId <= 8; userId++) {
                    stalled.add(service.complete(userId, List.of(new OranguService.Turn("user", "Help")))
                            .toCompletableFuture());
                }
                for (CompletableFuture<String> future : stalled) {
                    ExecutionException ex = Assertions.assertThrows(ExecutionException.class,
                            () -> future.get(3, TimeUnit.SECONDS));
                    Assertions.assertInstanceOf(WebApplicationException.class, ex.getCause());
                    Assertions.assertEquals(503, ((WebApplicationException) ex.getCause()).getResponse().getStatus());
                }
                Assertions.assertEquals(8, stalledConnections.get());

                // Verify all 8 per-user locks and all 8 global semaphore slots recovered after timeout cleanup.
                try (ServerSocket healthy = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))) {
                    AtomicInteger served = new AtomicInteger();
                    Thread healthyLoop = Thread.ofVirtual().start(() -> {
                        while (!healthy.isClosed()) {
                            try (Socket s = healthy.accept()) {
                                byte[] buf = new byte[1024];
                                s.getInputStream().read(buf);
                                String body = "{\"choices\":[{\"message\":{\"content\":\"Recovered\"}}]}";
                                String resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
                                        + body.length() + "\r\nConnection: close\r\n\r\n" + body;
                                s.getOutputStream().write(resp.getBytes(StandardCharsets.UTF_8));
                                s.getOutputStream().flush();
                                served.incrementAndGet();
                            } catch (IOException ignored) {
                                break;
                            }
                        }
                    });
                    try {
                        service.endpoint = Optional.of("http://127.0.0.1:" + healthy.getLocalPort() + "/v1");
                        for (long userId = 1; userId <= 8; userId++) {
                            String reply = service.complete(userId, List.of(new OranguService.Turn("user", "Retry")))
                                    .toCompletableFuture().get(3, TimeUnit.SECONDS);
                            Assertions.assertEquals("Recovered", reply);
                        }
                        Assertions.assertEquals(8, served.get());
                    } finally {
                        healthyLoop.interrupt();
                    }
                }
            } finally {
                acceptLoop.interrupt();
                for (Socket s : openSockets) {
                    try {
                        s.close();
                    } catch (IOException ignored) {
                    }
                }
                service.stop();
            }
        }
    }
}
