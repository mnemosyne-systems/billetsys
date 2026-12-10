/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.User;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.json.Json;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class UserProvisioningServiceTest {

    @Inject
    UserProvisioningService provisioningService;

    @Test
    void externalAndParticipantTypesSurviveSignIn() {
        createUser("prov-external", "prov-external@mnemosyne-systems.ai", User.TYPE_EXTERNAL, "kc-prov-external");
        createUser("prov-participant", "prov-participant@mnemosyne-systems.ai", User.TYPE_PARTICIPANT,
                "kc-prov-participant");

        provisioningService.getOrCreateUser(
                token("kc-prov-external", "prov-external@mnemosyne-systems.ai", true, "user", "offline_access"));
        provisioningService
                .getOrCreateUser(token("kc-prov-participant", "prov-participant@mnemosyne-systems.ai", true));

        Assertions.assertEquals(User.TYPE_EXTERNAL, typeOf("prov-external@mnemosyne-systems.ai"));
        Assertions.assertEquals(User.TYPE_PARTICIPANT, typeOf("prov-participant@mnemosyne-systems.ai"));
    }

    @Test
    void keycloakRoleSetsType() {
        createUser("prov-promoted", "prov-promoted@mnemosyne-systems.ai", User.TYPE_USER, "kc-prov-promoted");

        provisioningService
                .getOrCreateUser(token("kc-prov-promoted", "prov-promoted@mnemosyne-systems.ai", true, "support"));

        Assertions.assertEquals(User.TYPE_SUPPORT, typeOf("prov-promoted@mnemosyne-systems.ai"));
    }

    @Test
    void removedKeycloakRoleDemotesToUser() {
        createUser("prov-demoted", "prov-demoted@mnemosyne-systems.ai", User.TYPE_ADMIN, "kc-prov-demoted");

        provisioningService.getOrCreateUser(
                token("kc-prov-demoted", "prov-demoted@mnemosyne-systems.ai", true, "user", "offline_access"));

        Assertions.assertEquals(User.TYPE_USER, typeOf("prov-demoted@mnemosyne-systems.ai"));
    }

    @Test
    void newUserWithoutRoleIsUser() {
        User created = provisioningService
                .getOrCreateUser(token("kc-prov-new", "prov-new@mnemosyne-systems.ai", false, "user"));

        Assertions.assertNotNull(created);
        Assertions.assertEquals(User.TYPE_USER, typeOf("prov-new@mnemosyne-systems.ai"));
    }

    @Test
    void unverifiedEmailDoesNotLinkExistingAccount() {
        createUser("prov-unverified", "prov-unverified@mnemosyne-systems.ai", User.TYPE_ADMIN, null);

        User resolved = provisioningService
                .getOrCreateUser(token("kc-prov-unverified", "prov-unverified@mnemosyne-systems.ai", false, "user"));

        Assertions.assertNull(resolved);
        List<User> users = User.list("email", "prov-unverified@mnemosyne-systems.ai");
        Assertions.assertEquals(1, users.size());
        Assertions.assertNull(users.get(0).keycloakId);
    }

    @Test
    void verifiedEmailLinksExistingAccount() {
        createUser("prov-verified", "prov-verified@mnemosyne-systems.ai", User.TYPE_USER, null);

        User resolved = provisioningService
                .getOrCreateUser(token("kc-prov-verified", "prov-verified@mnemosyne-systems.ai", true, "user"));

        Assertions.assertNotNull(resolved);
        User stored = User.find("email", "prov-verified@mnemosyne-systems.ai").firstResult();
        Assertions.assertEquals("kc-prov-verified", stored.keycloakId);
    }

    private void createUser(String name, String email, String type, String keycloakId) {
        QuarkusTransaction.requiringNew().run(() -> {
            User user = new User();
            user.name = name;
            user.email = email;
            user.type = type;
            user.keycloakId = keycloakId;
            user.persist();
        });
    }

    private String typeOf(String email) {
        User user = User.find("email", email).firstResult();
        Assertions.assertNotNull(user);
        return user.type;
    }

    private static JsonWebToken token(String subject, String email, boolean emailVerified, String... roles) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        claims.put("email", email);
        claims.put("email_verified", emailVerified);
        claims.put("preferred_username", email.substring(0, email.indexOf('@')));
        claims.put("realm_access",
                Json.createObjectBuilder().add("roles", Json.createArrayBuilder(List.of(roles))).build());
        return new JsonWebToken() {
            @Override
            public String getName() {
                return subject;
            }

            @Override
            public Set<String> getClaimNames() {
                return claims.keySet();
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> T getClaim(String claimName) {
                return (T) claims.get(claimName);
            }
        };
    }
}
