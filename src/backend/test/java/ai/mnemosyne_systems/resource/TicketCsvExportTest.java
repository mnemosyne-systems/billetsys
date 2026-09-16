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
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.transaction.Transactional;
import java.nio.charset.StandardCharsets;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TicketCsvExportTest extends AccessTestSupport {

    private static final String HEADER = "ticket_name,title,status,date,category,support_user,support_email,company,"
            + "entitlement,level,affects_version,resolved_version";

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportCanExportAssignedTicketsAsCsv() {
        Ticket ticket = supportTicket("Csv Export Co", "Csv export sample message.");

        String csv = RestAssured.given().get("/api/support/tickets/export").then().statusCode(200)
                .contentType(Matchers.startsWith("text/csv"))
                .header("Content-Disposition", Matchers.containsString("tickets-assigned.csv")).extract().asString();
        Assertions.assertTrue(csv.contains(HEADER));
        Assertions.assertTrue(csv.contains(ticket.name));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportExportQuotesSpecialCharacters() {
        Ticket ticket = supportTicket("Csv Export Quote Co", "Csv export quoting message.");
        setTicketTitle(ticket.id, "Export, \"quoted\" title");

        String csv = RestAssured.given().get("/api/support/tickets/export").then().statusCode(200).extract().asString();
        Assertions.assertTrue(csv.contains("\"Export, \"\"quoted\"\" title\""));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportExportKeepsFormulasAsText() {
        Ticket ticket = supportTicket("Csv Export Formula Co", "Csv export formula message.");
        setTicketTitle(ticket.id, "=HYPERLINK(\"http://example.com\",\"x\")");

        String csv = RestAssured.given().get("/api/support/tickets/export").then().statusCode(200).extract().asString();
        Assertions.assertTrue(csv.contains("\"'=HYPERLINK(\"\"http://example.com\"\",\"\"x\"\")\""), csv);

        for (String lead : new String[] { "+1+1", "-2+3", "@SUM(1)", "\tcmd", "\rcmd" }) {
            setTicketTitle(ticket.id, lead);
            String out = RestAssured.given().get("/api/support/tickets/export").then().statusCode(200).extract()
                    .asString();
            Assertions.assertFalse(out.contains("," + lead + ","), "unprotected cell " + lead.strip());
        }

        setTicketTitle(ticket.id, "Plain title");
        String plain = RestAssured.given().get("/api/support/tickets/export").then().statusCode(200).extract()
                .asString();
        Assertions.assertTrue(plain.contains(",Plain title,"));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportExportRespectsSearchFilter() {
        Ticket ticket = supportTicket("Csv Export Filter Co", "Csv export filter message.");

        String filtered = RestAssured.given().queryParam("q", ticket.name).get("/api/support/tickets/export").then()
                .statusCode(200).extract().asString();
        Assertions.assertTrue(filtered.contains(ticket.name));

        assertOnlyHeader(RestAssured.given().queryParam("q", "no-such-ticket-xyz").get("/api/support/tickets/export")
                .then().statusCode(200).extract().asString());
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportSearchExportAppliesTheSearchCriteria() {
        Ticket ticket = supportTicket("Csv Export Search Co", "Csv export search message.");

        String found = RestAssured.given().queryParam("q", ticket.name).get("/api/support/tickets/search/export").then()
                .statusCode(200).contentType(Matchers.startsWith("text/csv"))
                .header("Content-Disposition", Matchers.containsString("tickets-search.csv")).extract().asString();
        Assertions.assertTrue(found.contains(ticket.name));

        assertOnlyHeader(RestAssured.given().queryParam("q", "no-such-ticket-xyz")
                .get("/api/support/tickets/search/export").then().statusCode(200).extract().asString());
    }

    @Test
    void exportRequiresAuthentication() {
        RestAssured.given().redirects().follow(false).get("/api/support/tickets/export").then().statusCode(401);
        RestAssured.given().redirects().follow(false).get("/api/support/tickets/search/export").then().statusCode(401);
        RestAssured.given().redirects().follow(false).get("/api/user/tickets/export").then().statusCode(401);
        RestAssured.given().redirects().follow(false).get("/api/user/tickets/search/export").then().statusCode(401);
        RestAssured.given().redirects().follow(false).get("/api/superuser/tickets/export").then().statusCode(401);
        RestAssured.given().redirects().follow(false).get("/api/superuser/tickets/search/export").then()
                .statusCode(401);
    }

    @Test
    @TestSecurity(user = "user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = "user@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "user") })
    void userCanExportOwnTicketsAsCsv() {
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Csv Export User Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, "Csv export user message.");

        String csv = RestAssured.given().get("/api/user/tickets/export").then().statusCode(200)
                .contentType(Matchers.startsWith("text/csv")).extract().asString();
        Assertions.assertTrue(csv.contains(HEADER));
        Assertions.assertTrue(csv.contains(ticket.name));
        Assertions.assertTrue(csv.getBytes(StandardCharsets.UTF_8).length > 0);

        String searched = RestAssured.given().queryParam("q", ticket.name).get("/api/user/tickets/search/export").then()
                .statusCode(200).extract().asString();
        Assertions.assertTrue(searched.contains(ticket.name));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser") })
    void superuserCanExportTicketsAsCsv() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Csv Export Superuser Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, "Csv export superuser message.");

        String csv = RestAssured.given().get("/api/superuser/tickets/export").then().statusCode(200)
                .contentType(Matchers.startsWith("text/csv")).extract().asString();
        Assertions.assertTrue(csv.contains(HEADER));
        Assertions.assertTrue(csv.contains(ticket.name));

        String searched = RestAssured.given().queryParam("q", ticket.name).get("/api/superuser/tickets/search/export")
                .then().statusCode(200).extract().asString();
        Assertions.assertTrue(searched.contains(ticket.name));
    }

    private Ticket supportTicket(String company, String message) {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("support2", "support2@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany(company);
        ensureCompanyUsers(companyId, "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, message);
        return ticket;
    }

    private static void assertOnlyHeader(String csv) {
        String body = csv.startsWith("\uFEFF") ? csv.substring(1) : csv;
        Assertions.assertEquals(HEADER, body.lines().filter(line -> !line.isBlank()).toList().get(0));
        Assertions.assertEquals(1, body.lines().filter(line -> !line.isBlank()).count());
    }

    @Transactional
    void setTicketTitle(Long ticketId, String title) {
        Ticket ticket = Ticket.findById(ticketId);
        Assertions.assertNotNull(ticket);
        ticket.title = title;
    }
}
