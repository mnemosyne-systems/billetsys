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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@ApplicationScoped
public class OranguService {
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ScheduledExecutorService timeoutScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "orangu-timeout");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();
    private final Semaphore capacity = new Semaphore(8);
    Duration requestTimeout = Duration.ofSeconds(60);

    @Inject
    ObjectMapper mapper;

    @ConfigProperty(name = "orangu.endpoint")
    Optional<String> endpoint;
    @ConfigProperty(name = "orangu.api-key")
    Optional<String> apiKey;
    @ConfigProperty(name = "orangu.model")
    Optional<String> model;

    public boolean isEnabled() {
        return resolvedEndpoint().isPresent();
    }

    private Optional<String> resolvedEndpoint() {
        return endpoint == null ? Optional.empty() : endpoint.map(String::trim).filter(value -> !value.isEmpty());
    }

    public record Turn(String role, String content) {
    }

    public CompletionStage<String> complete(Long userId, List<Turn> messages) {
        String configuredEndpoint = resolvedEndpoint().orElse(null);
        if (configuredEndpoint == null) {
            throw error(503, "orangu assistance is disabled");
        }
        if (!activeUsers.add(userId)) {
            throw error(429, "An orangu request is already in progress for your account");
        }
        if (!capacity.tryAcquire()) {
            activeUsers.remove(userId);
            throw error(503, "orangu assistance is busy, please try again later");
        }
        AtomicBoolean completed = new AtomicBoolean(false);
        ScheduledFuture<?> deadline = null;
        CompletableFuture<HttpResponse<String>> responseFuture = null;
        try {
            String base = configuredEndpoint.replaceAll("/+$", "");
            URI uri = URI.create(base + (base.endsWith("/v1") ? "" : "/v1") + "/chat/completions");
            if (!List.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid orangu endpoint");
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("messages", messages);
            body.put("stream", false);
            body.put("max_tokens", 1024);
            model.ifPresent(value -> body.put("model", value));
            Duration timeout = effectiveTimeout();
            HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(timeout)
                    .header("Content-Type", "application/json").header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            apiKey.ifPresent(value -> request.header("Authorization", "Bearer " + value));
            responseFuture = client.sendAsync(request.build(),
                    HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofString(), 131072));
            CompletableFuture<HttpResponse<String>> upstream = responseFuture;
            CompletableFuture<String> result = new CompletableFuture<>();
            deadline = timeoutScheduler.schedule(() -> {
                if (completed.compareAndSet(false, true)) {
                    upstream.cancel(true);
                    release(userId);
                    result.completeExceptionally(unavailable());
                }
            }, timeout.toMillis(), TimeUnit.MILLISECONDS);
            ScheduledFuture<?> scheduledDeadline = deadline;
            // Expose only a view of completion: a cancelled caller must not release
            // admission while the upstream HTTP request is still running.
            upstream.whenComplete((response, failure) -> {
                scheduledDeadline.cancel(false);
                if (!completed.compareAndSet(false, true)) {
                    return;
                }
                String reply = null;
                Throwable error = null;
                try {
                    reply = extractReply(response, failure);
                } catch (Throwable t) {
                    error = t instanceof WebApplicationException ? t : unavailable();
                } finally {
                    release(userId);
                }
                if (error != null) {
                    result.completeExceptionally(error);
                } else {
                    result.complete(reply);
                }
            });
            return result.minimalCompletionStage();
        } catch (RuntimeException e) {
            if (deadline != null) {
                deadline.cancel(false);
            }
            if (responseFuture != null) {
                responseFuture.cancel(true);
            }
            if (completed.compareAndSet(false, true)) {
                release(userId);
            }
            throw unavailable();
        }
    }

    private String extractReply(HttpResponse<String> response, Throwable failure) {
        if (failure != null || response == null || response.statusCode() != 200) {
            throw unavailable();
        }
        try {
            var root = mapper.readTree(response.body());
            if (root == null) {
                throw unavailable();
            }
            var content = root.path("choices").path(0).path("message").path("content");
            if (!content.isString() || content.asString().isBlank() || content.asString().length() > 16000) {
                throw unavailable();
            }
            return content.asString();
        } catch (JacksonException e) {
            throw unavailable();
        }
    }

    private Duration effectiveTimeout() {
        return requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero() ? Duration.ofSeconds(60)
                : requestTimeout;
    }

    private void release(Long userId) {
        activeUsers.remove(userId);
        capacity.release();
    }

    private static WebApplicationException unavailable() {
        return error(503, "orangu assistance is unavailable, please try again later");
    }

    private static WebApplicationException error(int status, String message) {
        return new WebApplicationException(message,
                Response.status(status).type(MediaType.TEXT_PLAIN_TYPE).entity(message).build());
    }

    @PreDestroy
    void stop() {
        timeoutScheduler.shutdownNow();
        client.shutdownNow();
    }
}
