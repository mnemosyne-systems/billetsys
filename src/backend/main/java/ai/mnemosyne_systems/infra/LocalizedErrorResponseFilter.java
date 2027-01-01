/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import ai.mnemosyne_systems.util.CurrentUser;
import io.quarkus.arc.Arc;
import io.quarkus.runtime.annotations.RegisterResourceBundle;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import java.util.Locale;
import java.util.ResourceBundle;

@Provider
@RegisterResourceBundle(bundleName = "errors.Messages")
public class LocalizedErrorResponseFilter implements ContainerResponseFilter {

    public static final String PREFERRED_LOCALE_PROPERTY = LocalizedErrorResponseFilter.class.getName()
            + ".preferredLocale";

    @Inject
    CurrentUser currentUser;

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        if (response.getStatus() < 400 || !(response.getEntity() instanceof String message)) {
            return;
        }
        ResourceBundle english = ResourceBundle.getBundle("errors.Messages", Locale.ROOT,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        if (!english.containsKey(message)) {
            return;
        }
        Locale locale;
        if (request.getProperty(PREFERRED_LOCALE_PROPERTY) instanceof Locale resolved) {
            locale = resolved;
        } else {
            // Async completions can resume outside CDI request scope; fall back to request headers safely.
            locale = Arc.container().requestContext().isActive()
                    ? currentUser.preferredLocale(request.getAcceptableLanguages())
                    : CurrentUser.acceptedLocale(request.getAcceptableLanguages());
        }
        ResourceBundle labels = ResourceBundle.getBundle("errors.Messages", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
        response.setEntity(labels.getString(message));
    }
}
