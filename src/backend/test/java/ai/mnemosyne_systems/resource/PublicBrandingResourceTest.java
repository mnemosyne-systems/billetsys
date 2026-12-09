/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PublicBrandingResourceTest {

    @Test
    void brandingIsPublicAndReadableFromAnyOrigin() {
        String session = "/api/app/session";
        String name = RestAssured.given().get(session).then().statusCode(200).extract().path("installationCompanyName");
        String headerFooterColor = RestAssured.given().get(session).then().extract()
                .path("installationHeaderFooterColor");

        RestAssured.given().header("Origin", "http://localhost:8180").get("/api/public/branding").then().statusCode(200)
                .header("Access-Control-Allow-Origin", "*").body("name", Matchers.equalTo(name))
                .body("headerFooterColor", Matchers.equalTo(headerFooterColor))
                .body("headersColor", Matchers.matchesPattern("^#[0-9a-fA-F]{6}$"))
                .body("buttonsColor", Matchers.matchesPattern("^#[0-9a-fA-F]{6}$"))
                .body("logo", Matchers.startsWith("data:image/"));
    }
}
