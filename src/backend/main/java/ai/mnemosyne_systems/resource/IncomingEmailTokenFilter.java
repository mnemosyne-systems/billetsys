/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.event.Observes;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

// Runs before the multipart body is read.
@Provider
@Priority(Priorities.AUTHENTICATION)
public class IncomingEmailTokenFilter implements ContainerRequestFilter {

    private static final Logger LOGGER = Logger.getLogger(IncomingEmailTokenFilter.class);
    private static final String BEARER = "Bearer ";

    @Context
    ResourceInfo resourceInfo;

    @ConfigProperty(name = "ticket.mail.incoming.enabled", defaultValue = "false")
    boolean enabled;

    @ConfigProperty(name = "ticket.mail.incoming.token")
    Optional<String> token;

    void onStart(@Observes StartupEvent event) {
        if (enabled && configuredToken() == null) {
            LOGGER.error("POST /mail/incoming stays disabled: set MAIL_INCOMING_TOKEN to enable it");
        }
    }

    @Override
    public void filter(ContainerRequestContext request) {
        if (resourceInfo.getResourceClass() != IncomingEmailResource.class) {
            return;
        }
        String expected = configuredToken();
        if (!enabled || expected == null) {
            request.abortWith(Response.status(Response.Status.NOT_FOUND).build());
            return;
        }
        String header = request.getHeaderString(HttpHeaders.AUTHORIZATION);
        String provided = header != null && header.regionMatches(true, 0, BEARER, 0, BEARER.length())
                ? header.substring(BEARER.length()).trim()
                : "";
        if (!MessageDigest.isEqual(sha256(provided), sha256(expected))) {
            request.abortWith(Response.status(Response.Status.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer").build());
        }
    }

    private String configuredToken() {
        return token.map(String::trim).filter(value -> !value.isEmpty()).orElse(null);
    }

    // Hashing first keeps the comparison constant time regardless of length.
    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
