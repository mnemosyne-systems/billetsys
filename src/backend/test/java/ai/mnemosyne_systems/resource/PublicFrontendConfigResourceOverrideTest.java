/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(PublicFrontendConfigResourceOverrideTest.OverrideProfile.class)
class PublicFrontendConfigResourceOverrideTest {

    @Test
    void frontendConfigReflectsOverriddenValues() {
        RestAssured.given().get("/api/public/frontend-config").then().statusCode(200)
                .header("Cache-Control", Matchers.containsString("no-store"))
                .body("keycloakUrl", Matchers.equalTo("https://sso.example.com"))
                .body("keycloakRealm", Matchers.equalTo("production"))
                .body("keycloakClientId", Matchers.equalTo("billetsys-web")).body("$", Matchers.aMapWithSize(3));
    }

    public static class OverrideProfile implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("billetsys.keycloak.url", "https://sso.example.com", "billetsys.keycloak.realm", "production",
                    "billetsys.keycloak.frontend-client-id", "billetsys-web");
        }
    }
}
