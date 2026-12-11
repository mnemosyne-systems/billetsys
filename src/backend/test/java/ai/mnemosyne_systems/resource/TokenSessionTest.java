/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.User;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Produces;
import java.util.Set;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(TokenSessionTest.TokenProfile.class)
class TokenSessionTest extends AccessTestSupport {

    private static final String EMAIL = "tst-user@mnemosyne-systems.ai";

    // OIDC is off in tests, so the token is offered the way OIDC offers it in production.
    @Alternative
    public static class TokenProducer {
        @Produces
        @Dependent
        JsonWebToken token(SecurityIdentity identity) {
            return identity.getPrincipal() instanceof JsonWebToken token ? token : null;
        }
    }

    public static class TokenProfile implements QuarkusTestProfile {
        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(TokenProducer.class);
        }
    }

    @Test
    @TestSecurity(user = "tst-user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = EMAIL), @Claim(key = "email_verified", value = "false"),
            @Claim(key = "sub", value = "tst-new-subject") })
    void tokenWithNewSubjectForExistingEmail() {
        ensureUser("tst-user", EMAIL, User.TYPE_USER);
        RestAssured.given().get("/api/user/tickets").then().statusCode(403).contentType("application/json")
                .body("error", Matchers.equalTo("email_unverified"));
        RestAssured.given().get("/api/app/session").then().statusCode(200)
                .body("authenticated", Matchers.equalTo(false)).body("emailUnverified", Matchers.equalTo(true));
    }
}
