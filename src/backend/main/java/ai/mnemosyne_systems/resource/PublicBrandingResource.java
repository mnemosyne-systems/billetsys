/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.infra.BrandingProvider;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * The installation branding for the Keycloak login theme (contrib/keycloak/themes/billetsys), which runs on another
 * origin. The branding is public, so any origin may read it, without credentials.
 */
@Path("/api/public/branding")
@Produces(MediaType.APPLICATION_JSON)
@PermitAll
public class PublicBrandingResource {

    @Inject
    BrandingProvider brandingProvider;

    @GET
    public Response branding() {
        PublicBranding branding = new PublicBranding(brandingProvider.installationCompanyName(),
                brandingProvider.installationLogoBase64(), brandingProvider.installationHeaderFooterColor(),
                brandingProvider.installationHeadersColor(), brandingProvider.installationButtonsColor());
        return Response.ok(branding).header("Access-Control-Allow-Origin", "*").build();
    }

    @RegisterForReflection
    public record PublicBranding(String name, String logo, String headerFooterColor, String headersColor,
            String buttonsColor) {
    }
}
