/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import ai.mnemosyne_systems.util.CurrentUser;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

@Provider
public class NotFoundMapper implements ExceptionMapper<NotFoundException> {

    @Inject
    CurrentUser currentUser;

    @Context
    HttpHeaders headers;

    @Override
    public Response toResponse(NotFoundException exception) {
        try {
            currentUser.getOrNull();
        } catch (RuntimeException ignored) {
            // Fall back to accepted languages if the identity store is unavailable.
        }
        return ReactErrorPage.notFound(currentUser.preferredLocale(headers.getAcceptableLanguages()));
    }
}
