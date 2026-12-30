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
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TicketSearchTitleTest extends AccessTestSupport {

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void supportListAndExportMatchTicketTitle() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("support2", "support2@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Title Search Support Co");
        ensureCompanyUsers(companyId, "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, "Body without search token.");
        setTicketTitle(ticket.id, "ReplicationLagTitleMarker");

        RestAssured.given().queryParam("q", "replicationlagtitlemarker").get("/api/support/tickets").then()
                .statusCode(200).body("items.id", Matchers.hasItem(ticket.id.intValue()));

        String csv = RestAssured.given().queryParam("q", "replicationlagtitlemarker").get("/api/support/tickets/export")
                .then().statusCode(200).extract().asString();
        Assertions.assertTrue(csv.contains(ticket.name));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser") })
    void superuserListAndExportMatchTicketTitle() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("support2", "support2@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Title Search Superuser Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, "Superuser body without search token.");
        setTicketTitle(ticket.id, "SuperuserTitleSearchMarker");

        RestAssured.given().queryParam("q", "superusertitlesearchmarker").get("/api/superuser/tickets").then()
                .statusCode(200).body("items.id", Matchers.hasItem(ticket.id.intValue()));

        String csv = RestAssured.given().queryParam("q", "superusertitlesearchmarker")
                .get("/api/superuser/tickets/export").then().statusCode(200).extract().asString();
        Assertions.assertTrue(csv.contains(ticket.name));
    }

    @Test
    @TestSecurity(user = "user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = "user@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "user") })
    void userListAndExportMatchTicketTitle() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("support2", "support2@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Title Search User Co");
        ensureCompanyUsers(companyId, "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        ensureMessage(ticket, "User body without search token.");
        setTicketTitle(ticket.id, "UserTitleSearchMarker");

        RestAssured.given().queryParam("q", "usertitlesearchmarker").get("/api/user/tickets").then().statusCode(200)
                .body("items.id", Matchers.hasItem(ticket.id.intValue()));

        String csv = RestAssured.given().queryParam("q", "usertitlesearchmarker").get("/api/user/tickets/export").then()
                .statusCode(200).extract().asString();
        Assertions.assertTrue(csv.contains(ticket.name));
    }

    @Transactional
    void setTicketTitle(Long ticketId, String title) {
        Ticket ticket = Ticket.findById(ticketId);
        Assertions.assertNotNull(ticket);
        ticket.title = title;
    }
}
