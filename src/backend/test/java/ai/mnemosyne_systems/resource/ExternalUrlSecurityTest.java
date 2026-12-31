/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.util.ExternalUrlSupport;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.ws.rs.BadRequestException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ExternalUrlSecurityTest extends AccessTestSupport {

    @Test
    @TestSecurity(user = "support1@mnemosyne-systems.ai", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void externalPreviewBlocksLocalPrivateTargetsAndSandboxesHtml() throws IOException {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);

        AtomicBoolean localEndpointHit = new AtomicBoolean(false);
        HttpServer localServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        localServer.createContext("/secret", exchange -> {
            localEndpointHit.set(true);
            byte[] body = "internal-secret".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        localServer.start();
        try {
            int port = localServer.getAddress().getPort();
            RestAssured.given().queryParam("url", "http://127.0.0.1:" + port + "/secret")
                    .get("/tickets/external-preview").then().statusCode(400);
            Assertions.assertFalse(localEndpointHit.get(), "Loopback SSRF target must never be requested");

            RestAssured.given().queryParam("url", "http://localhost:" + port + "/secret")
                    .get("/tickets/external-preview").then().statusCode(400);
            RestAssured.given().queryParam("url", "http://[::1]:" + port + "/secret").get("/tickets/external-preview")
                    .then().statusCode(400);
            RestAssured.given().queryParam("url", "http://169.254.169.254/latest/meta-data/")
                    .get("/tickets/external-preview").then().statusCode(400);
            RestAssured.given().queryParam("url", "http://10.0.0.1/admin").get("/tickets/external-preview").then()
                    .statusCode(400);
            RestAssured.given().queryParam("url", "http://192.168.1.1/").get("/tickets/external-preview").then()
                    .statusCode(400);
            RestAssured.given().queryParam("url", "http://user:pass@example.com/").get("/tickets/external-preview")
                    .then().statusCode(400);
            RestAssured.given().queryParam("url", "javascript:alert(1)").get("/tickets/external-preview").then()
                    .statusCode(400);

            Assertions.assertThrows(BadRequestException.class,
                    () -> ExternalUrlSupport.validatePreviewUri(URI.create("http://172.16.0.1/internal")));
            Assertions.assertThrows(BadRequestException.class,
                    () -> ExternalUrlSupport.validatePreviewUri(URI.create("http://100.64.0.1/internal")));
            Assertions.assertThrows(BadRequestException.class,
                    () -> ExternalUrlSupport.validatePreviewUri(URI.create("http://[fc00::1]/internal")));
        } finally {
            localServer.stop(0);
        }

        RestAssured.given().queryParam("url", "https://github.com/mnemosyne-systems/billetsys/issues/6")
                .get("/tickets/external-preview").then().statusCode(200).header("Content-Security-Policy", "sandbox")
                .header("X-Content-Type-Options", "nosniff").body(Matchers
                        .containsString("<title>https://github.com/mnemosyne-systems/billetsys/issues/6</title>"));
    }

    @Test
    @TestSecurity(user = "support1@mnemosyne-systems.ai", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void externalIssueLinkRejectsUnsafeSchemesAcrossUpdatesAndImports() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureEntitlement("Starter", "Email support");
        ensureLevel("Normal", "Normal response level", 1440, "White");
        Long companyId = ensureCompany("Ext Link Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        Version affectsVersion = ensureVersion(ticket.companyEntitlement.entitlement, "1.0.0");

        RestAssured.given().redirects().follow(false).formParam("status", "Open").formParam("companyId", companyId)
                .formParam("companyEntitlementId", ticket.companyEntitlement.id)
                .formParam("affectsVersionId", affectsVersion.id).formParam("externalIssueLink", "javascript:alert(1)")
                .post("/tickets/" + ticket.id).then().statusCode(400);

        RestAssured.given().redirects().follow(false).formParam("title", ticket.displayTitle())
                .formParam("status", "Open").formParam("companyId", companyId)
                .formParam("companyEntitlementId", ticket.companyEntitlement.id)
                .formParam("affectsVersionId", affectsVersion.id)
                .formParam("externalIssueLink", "data:text/html,<script>alert(1)</script>")
                .post("/support/tickets/" + ticket.id).then().statusCode(400);

        RestAssured.given().redirects().follow(false).formParam("status", "Open").formParam("companyId", companyId)
                .formParam("companyEntitlementId", ticket.companyEntitlement.id)
                .formParam("affectsVersionId", affectsVersion.id)
                .formParam("externalIssueLink", "https://example.com/issues/42").post("/tickets/" + ticket.id).then()
                .statusCode(303);

        Ticket refreshed = refreshedTicket(ticket.id);
        Assertions.assertEquals("https://example.com/issues/42", refreshed.externalIssueLink);

        String csv = "source_key,title,company,entitlement,status,initial_message,external_issue_link\n"
                + "SEC-1,Bad link,Ext Link Co,Starter,Open,Initial body,javascript:alert(1)\n";
        RestAssured.given().multiPart("file", "bad-link.csv", csv.getBytes(StandardCharsets.UTF_8), "text/csv")
                .post("/api/ticket-imports/csv").then().statusCode(200).body("createdCount", Matchers.equalTo(0))
                .body("failedCount", Matchers.equalTo(1))
                .body("results[0].errorMessage", Matchers.containsString("http:// or https://"));
    }
}
