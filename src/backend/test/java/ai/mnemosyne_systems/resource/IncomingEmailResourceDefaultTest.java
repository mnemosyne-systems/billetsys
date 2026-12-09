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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class IncomingEmailResourceDefaultTest extends AccessTestSupport {

    @Test
    void incomingMailEndpointIsOffByDefault() {
        String body = "Default off " + System.nanoTime();
        RestAssured.given().contentType("multipart/form-data").header("Authorization", "Bearer anything")
                .multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Disabled endpoint")
                .multiPart("body", body).post("/mail/incoming").then().statusCode(404);
        Assertions.assertNull(findMessageByBody(body));
    }
}
