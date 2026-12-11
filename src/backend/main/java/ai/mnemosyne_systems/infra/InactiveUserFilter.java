/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.util.CurrentUser;
import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import java.util.Map;

@Provider
@Priority(Priorities.AUTHORIZATION)
public class InactiveUserFilter implements ContainerRequestFilter {

    @Inject
    CurrentUser currentUser;

    @Override
    public void filter(ContainerRequestContext requestContext) {
        if (currentUser.isAnonymous() || isPublic(requestContext.getUriInfo().getPath())) {
            return;
        }
        User user = currentUser.getOrNull();
        if (user == null && currentUser.isEmailUnverified()) {
            requestContext.abortWith(Response.status(Response.Status.FORBIDDEN).type(MediaType.APPLICATION_JSON)
                    .entity(Map.of("error", "email_unverified", "message", CurrentUser.EMAIL_UNVERIFIED_MESSAGE))
                    .build());
            return;
        }
        if (user != null && !user.active) {
            requestContext.abortWith(Response.status(Response.Status.FORBIDDEN).type(MediaType.TEXT_PLAIN)
                    .entity("Account is deactivated").build());
        }
    }

    // The session endpoint reports inactive users as signed out instead.
    private static boolean isPublic(String path) {
        String normalized = path.startsWith("/") ? path : "/" + path;
        return normalized.equals("/api/app/session") || normalized.startsWith("/api/public/")
                || normalized.startsWith("/api/cap/");
    }
}
