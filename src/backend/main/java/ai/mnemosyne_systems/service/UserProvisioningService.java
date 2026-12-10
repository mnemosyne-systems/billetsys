/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.User;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.util.List;

@ApplicationScoped
public class UserProvisioningService {

    /**
     * Returns the user for the token, linking or creating it when needed. Returns null when the token's email belongs
     * to an existing account but is not verified.
     */
    @Transactional
    public User getOrCreateUser(JsonWebToken jwt) {

        String keycloakId = jwt.getSubject(); // "sub"
        String email = jwt.getClaim("email");
        boolean emailVerified = isTrue(jwt.getClaim("email_verified"));
        String username = jwt.getClaim("preferred_username");
        String fullName = jwt.getClaim("name");
        jakarta.json.JsonObject realmAccess = jwt.getClaim("realm_access");
        List<String> roles = realmAccess != null && realmAccess.containsKey("roles") ? realmAccess.getJsonArray("roles")
                .getValuesAs(JsonString.class).stream().map(JsonString::getString).toList() : List.of();
        String keycloakType = resolveType(roles);

        User user = User.find("keycloakId", keycloakId).firstResult();
        if (user == null && email != null) {
            User byEmail = User.find("email", email).firstResult();
            if (byEmail != null && !emailVerified) {
                return null;
            }
            user = byEmail;
        }

        if (user != null) {
            user.keycloakId = keycloakId;
            if (emailVerified) {
                user.email = email;
            }
            user.name = username;
            user.fullName = fullName;
            if (keycloakType != null) {
                user.type = keycloakType;
            } else if (isRoleMappedType(user.type)) {
                user.type = User.TYPE_USER;
            }
            return user;
        }

        user = new User();
        user.keycloakId = keycloakId;
        user.email = email;
        user.name = username;
        user.fullName = fullName;
        user.type = keycloakType != null ? keycloakType : User.TYPE_USER;

        user.persist();
        return user;
    }

    // Staff types come only from Keycloak roles; user, external and participant are set in the app.
    private String resolveType(List<String> roles) {
        if (roles.contains("admin"))
            return User.TYPE_ADMIN;
        if (roles.contains("support"))
            return User.TYPE_SUPPORT;
        if (roles.contains("tam"))
            return User.TYPE_TAM;
        if (roles.contains("superuser"))
            return User.TYPE_SUPERUSER;
        return null;
    }

    private static boolean isRoleMappedType(String type) {
        return User.TYPE_ADMIN.equals(type) || User.TYPE_SUPPORT.equals(type) || User.TYPE_TAM.equals(type)
                || User.TYPE_SUPERUSER.equals(type);
    }

    private static boolean isTrue(Object claim) {
        if (claim instanceof Boolean value) {
            return value;
        }
        if (claim instanceof JsonValue value) {
            return value.getValueType() == JsonValue.ValueType.TRUE;
        }
        return claim != null && "true".equalsIgnoreCase(claim.toString());
    }
}
