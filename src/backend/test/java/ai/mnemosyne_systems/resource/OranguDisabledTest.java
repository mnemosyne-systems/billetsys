/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.hamcrest.Matchers.is;

@QuarkusTest
class OranguDisabledTest {
    @Test
    @TestSecurity(user = "user1", roles = "user")
    void disabledByDefault() {
        RestAssured.given().get("/api/orangu").then().statusCode(200).body("enabled", is(false));
        RestAssured.given().contentType(ContentType.JSON).body(Map.of("prompt", "Help")).post("/api/orangu/chat").then()
                .statusCode(503).contentType(ContentType.TEXT).body(is("Orangu assistance is disabled."));
    }
}
