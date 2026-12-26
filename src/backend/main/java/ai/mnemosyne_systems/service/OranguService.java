/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@ApplicationScoped
public class OranguService {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();
    private final Semaphore capacity = new Semaphore(8);

    @Inject
    ObjectMapper mapper;

    @ConfigProperty(name = "orangu.enabled", defaultValue = "false")
    boolean enabled;
    @ConfigProperty(name = "orangu.endpoint", defaultValue = "http://localhost:8100")
    String endpoint;
    @ConfigProperty(name = "orangu.api-key")
    Optional<String> apiKey;
    @ConfigProperty(name = "orangu.model")
    Optional<String> model;

    public boolean isEnabled() {
        return enabled;
    }

    public record Turn(String role, String content) {
    }

    public CompletionStage<String> complete(Long userId, List<Turn> messages) {
        if (!enabled) {
            throw error(503, "Orangu assistance is disabled.");
        }
        if (!activeUsers.add(userId)) {
            throw error(429, "An Orangu request is already in progress for your account.");
        }
        if (!capacity.tryAcquire()) {
            activeUsers.remove(userId);
            throw error(503, "Orangu assistance is busy. Please try again later.");
        }
        try {
            String base = endpoint.replaceAll("/+$", "");
            URI uri = URI.create(base + (base.endsWith("/v1") ? "" : "/v1") + "/chat/completions");
            if (!List.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid Orangu endpoint");
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("messages", messages);
            body.put("stream", false);
            body.put("max_tokens", 1024);
            model.ifPresent(value -> body.put("model", value));
            HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60))
                    .header("Content-Type", "application/json").header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            apiKey.ifPresent(value -> request.header("Authorization", "Bearer " + value));
            // Expose only a view of completion: a cancelled caller must not release
            // admission while the upstream HTTP request is still running.
            return client
                    .sendAsync(request.build(),
                            HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofString(), 131072))
                    .handle((response, failure) -> {
                        try {
                            if (failure != null || response.statusCode() != 200) {
                                throw unavailable();
                            }
                            var root = mapper.readTree(response.body());
                            if (root == null) {
                                throw unavailable();
                            }
                            var content = root.path("choices").path(0).path("message").path("content");
                            if (!content.isString() || content.asString().isBlank()
                                    || content.asString().length() > 16000) {
                                throw unavailable();
                            }
                            return content.asString();
                        } catch (JacksonException e) {
                            throw unavailable();
                        } finally {
                            release(userId);
                        }
                    }).minimalCompletionStage();
        } catch (RuntimeException e) {
            release(userId);
            throw unavailable();
        }
    }

    private void release(Long userId) {
        activeUsers.remove(userId);
        capacity.release();
    }

    private static WebApplicationException unavailable() {
        return error(503, "Orangu assistance is unavailable. Please try again later.");
    }

    private static WebApplicationException error(int status, String message) {
        return new WebApplicationException(message,
                Response.status(status).type(MediaType.TEXT_PLAIN_TYPE).entity(message).build());
    }

    @PreDestroy
    void stop() {
        client.shutdownNow();
    }
}
