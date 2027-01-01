/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.util;

import ai.mnemosyne_systems.model.User;
import java.util.Locale;
import java.util.List;
import ai.mnemosyne_systems.service.UserProvisioningService;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.jwt.JsonWebToken;

@RequestScoped
public class CurrentUser {

    @Inject
    SecurityIdentity identity;

    @Inject
    Instance<JsonWebToken> jwt;

    @Inject
    UserProvisioningService provisioningService;

    public static final String EMAIL_UNVERIFIED_MESSAGE = "Your email address is not verified. Verify it in Keycloak, then sign in again.";

    private User resolved;
    private boolean loaded;
    private boolean emailUnverified;

    /**
     * Returns the User matching the current Keycloak principal, or null. Result is cached per-request so the DB is hit
     * at most once.
     */
    public User get() {
        if (!loaded) {
            resolved = load();
            loaded = true;
        }
        return resolved;
    }

    /**
     * Same as get() but returns null instead of throwing when the user is not found — useful for optional identity
     * checks.
     */
    public User getOrNull() {
        if (!loaded) {
            resolved = load();
            loaded = true;
        }
        return resolved;
    }

    /** True when the token's email matches an existing account but is not verified, so the two are not linked. */
    public boolean isEmailUnverified() {
        getOrNull();
        return emailUnverified;
    }

    /** Uses the identity already resolved for this request, including when rendering an error response. */
    public Locale preferredLocale(List<Locale> acceptedLanguages) {
        if (resolved != null) {
            return "de".equals(resolved.preferredLanguage) ? Locale.GERMAN : Locale.ROOT;
        }
        return acceptedLocale(acceptedLanguages);
    }

    /** Resolves a supported locale from Accept-Language headers when no request-scoped user is active. */
    public static Locale acceptedLocale(List<Locale> acceptedLanguages) {
        if (acceptedLanguages == null) {
            return Locale.ROOT;
        }
        return acceptedLanguages.stream()
                .filter(locale -> "en".equals(locale.getLanguage()) || "de".equals(locale.getLanguage())).findFirst()
                .orElse(Locale.ROOT);
    }

    public boolean isAnonymous() {
        return identity == null || identity.isAnonymous();
    }

    private User load() {
        if (isAnonymous()) {
            return null;
        }

        // Production path — real Keycloak JWT
        JsonWebToken token = keycloakToken();
        if (token != null) {
            // Never fall back to the principal name: it could link an unverified token to someone else's account.
            User user = provisioningService.getOrCreateUser(token);
            emailUnverified = user == null;
            return user;
        }

        // Test path — @TestSecurity sets principal name to the user() value
        // and @JwtSecurity injects claims including email
        String principal = identity.getPrincipal().getName();
        User user = User.find("email", principal).firstResult();
        if (user == null) {
            user = User.find("name", principal).firstResult();
        }
        return user;
    }

    private JsonWebToken keycloakToken() {
        if (jwt.isUnsatisfied()) {
            return null;
        }
        try {
            JsonWebToken token = jwt.get();
            return token.getSubject() != null && !token.getSubject().isBlank() ? token : null;
        } catch (Exception ignored) {
            return null;
        }
    }
}
