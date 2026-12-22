/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PublicFrontendConfigResourceTest {

    @Test
    void frontendConfigIsPublicAndUsesDefaults() {
        Response response = RestAssured.given().get("/api/public/frontend-config");

        response.then().statusCode(200).header("Cache-Control", Matchers.containsString("no-store"))
                .body("keycloakUrl", Matchers.equalTo("http://localhost:8180"))
                .body("keycloakRealm", Matchers.equalTo("billetsys"))
                .body("keycloakClientId", Matchers.equalTo("billetsys-frontend")).body("$", Matchers.aMapWithSize(3));

        assertNull(response.getHeader("Access-Control-Allow-Origin"));
        String body = response.asString();
        assertFalse(body.contains("billetsys-backend"));
        assertFalse(body.contains("123456"));
        assertFalse(body.toLowerCase().contains("secret"));
    }
}
