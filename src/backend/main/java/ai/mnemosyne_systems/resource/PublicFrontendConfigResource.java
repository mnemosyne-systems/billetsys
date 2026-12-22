/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Public Keycloak connection settings for the browser. Only non-secret values for the public frontend client are
 * returned; the backend client credentials stay on the server.
 */
@Path("/api/public/frontend-config")
@Produces(MediaType.APPLICATION_JSON)
@PermitAll
public class PublicFrontendConfigResource {

    @Inject
    @ConfigProperty(name = "billetsys.keycloak.url")
    String keycloakUrl;

    @Inject
    @ConfigProperty(name = "billetsys.keycloak.realm")
    String keycloakRealm;

    @Inject
    @ConfigProperty(name = "billetsys.keycloak.frontend-client-id")
    String keycloakClientId;

    @GET
    public Response frontendConfig() {
        FrontendConfig config = new FrontendConfig(keycloakUrl, keycloakRealm, keycloakClientId);
        return Response.ok(config).header("Cache-Control", "no-store").build();
    }

    @RegisterForReflection
    public record FrontendConfig(String keycloakUrl, String keycloakRealm, String keycloakClientId) {
    }
}
