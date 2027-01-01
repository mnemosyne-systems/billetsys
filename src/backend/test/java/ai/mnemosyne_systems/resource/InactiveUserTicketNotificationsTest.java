/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class InactiveUserTicketNotificationsTest extends AccessTestSupport {

    @Test
    void deactivatedUsersAreSkippedInTicketEmails() {
        ensureUser("active-req", "active-req@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("inactive-req", "inactive-req@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("active-tam", "active-tam@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("inactive-tam", "inactive-tam@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("active-sup", "active-sup@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("inactive-sup", "inactive-sup@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("inactive-part", "inactive-part@mnemosyne-systems.ai", User.TYPE_PARTICIPANT);
        ensureUser("inactive-ext", "inactive-ext@mnemosyne-systems.ai", User.TYPE_EXTERNAL);
        ensureUser("inactive-super", "inactive-super@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureDefaultCategories();

        Long companyId = ensureCompany("Inactive Mail Co");
        ensureCompanyUsers(companyId, "active-req@mnemosyne-systems.ai", "inactive-req@mnemosyne-systems.ai",
                "active-tam@mnemosyne-systems.ai", "inactive-tam@mnemosyne-systems.ai",
                "inactive-part@mnemosyne-systems.ai", "inactive-super@mnemosyne-systems.ai");

        Long ticketId = QuarkusTransaction.requiringNew().call(() -> {
            Company company = Company.findById(companyId);
            User inactiveReq = User.find("email", "inactive-req@mnemosyne-systems.ai").firstResult();
            User activeReq = User.find("email", "active-req@mnemosyne-systems.ai").firstResult();
            User activeTam = User.find("email", "active-tam@mnemosyne-systems.ai").firstResult();
            User inactiveTam = User.find("email", "inactive-tam@mnemosyne-systems.ai").firstResult();
            User activeSup = User.find("email", "active-sup@mnemosyne-systems.ai").firstResult();
            User inactiveSup = User.find("email", "inactive-sup@mnemosyne-systems.ai").firstResult();
            User inactivePart = User.find("email", "inactive-part@mnemosyne-systems.ai").firstResult();
            User inactiveExt = User.find("email", "inactive-ext@mnemosyne-systems.ai").firstResult();
            User inactiveSuper = User.find("email", "inactive-super@mnemosyne-systems.ai").firstResult();

            inactiveReq.active = false;
            inactiveTam.active = false;
            inactiveSup.active = false;
            inactivePart.active = false;
            inactiveExt.active = false;
            inactiveSuper.active = false;

            Ticket ticket = new Ticket();
            ticket.name = Ticket.nextName(company);
            ticket.title = "Inactive mail test ticket";
            ticket.status = "Assigned";
            ticket.company = company;
            ticket.requester = inactiveReq;
            ticket.tamUsers.addAll(List.of(activeTam, inactiveTam));
            ticket.supportUsers.addAll(List.of(activeSup, inactiveSup));
            ticket.userUsers.addAll(List.of(activeReq, inactivePart));
            ticket.externalUsers.add(inactiveExt);
            ticket.persist();
            return ticket.id;
        });

        mailbox.clear();
        QuarkusTransaction.requiringNew().run(() -> {
            Ticket ticket = Ticket.findById(ticketId);
            User activeSup = User.find("email", "active-sup@mnemosyne-systems.ai").firstResult();
            User activeReq = User.find("email", "active-req@mnemosyne-systems.ai").firstResult();

            Message publicMsg = new Message();
            publicMsg.body = "Public update";
            publicMsg.date = LocalDateTime.now();
            publicMsg.ticket = ticket;
            publicMsg.author = activeSup;
            publicMsg.isPublic = true;
            publicMsg.persist();
            ticketEmailService.notifyMessageChange(ticket, publicMsg, activeSup);

            Message internalCustomerMsg = new Message();
            internalCustomerMsg.body = "Internal customer note";
            internalCustomerMsg.date = LocalDateTime.now();
            internalCustomerMsg.ticket = ticket;
            internalCustomerMsg.author = activeReq;
            internalCustomerMsg.isPublic = false;
            internalCustomerMsg.persist();
            ticketEmailService.notifyMessageChange(ticket, internalCustomerMsg, activeReq);

            ticketEmailService.notifyStatusChange(ticket, "Open", activeSup);
        });

        Assertions.assertFalse(mailbox.getMailsSentTo("active-req@mnemosyne-systems.ai").isEmpty());
        Assertions.assertFalse(mailbox.getMailsSentTo("active-tam@mnemosyne-systems.ai").isEmpty());
        Assertions.assertFalse(mailbox.getMailsSentTo("active-sup@mnemosyne-systems.ai").isEmpty());

        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-req@mnemosyne-systems.ai").isEmpty());
        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-tam@mnemosyne-systems.ai").isEmpty());
        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-sup@mnemosyne-systems.ai").isEmpty());
        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-part@mnemosyne-systems.ai").isEmpty());
        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-ext@mnemosyne-systems.ai").isEmpty());
        Assertions.assertTrue(mailbox.getMailsSentTo("inactive-super@mnemosyne-systems.ai").isEmpty());
    }

    @Test
    @TestSecurity(user = "support1@mnemosyne-systems.ai", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void deactivatedTamsAreNotAutoAssigned() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam-active", "tam-active@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("tam-inactive", "tam-inactive@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();

        Long companyId = ensureCompany("Inactive TAM Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai", "tam-active@mnemosyne-systems.ai",
                "tam-inactive@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket managed = Ticket.findById(ticket.id);
            managed.tamUsers.clear();
            User inactiveTam = User.find("email", "tam-inactive@mnemosyne-systems.ai").firstResult();
            inactiveTam.active = false;
        });

        RestAssured.given().redirects().follow(false).post("/support/tickets/" + ticket.id + "/assign").then()
                .statusCode(303);

        List<String> assignedTamEmails = QuarkusTransaction.requiringNew().call(() -> {
            Ticket refreshed = Ticket.findById(ticket.id);
            return refreshed.tamUsers.stream().map(u -> u.email).toList();
        });
        Assertions.assertTrue(assignedTamEmails.contains("tam-active@mnemosyne-systems.ai"));
        Assertions.assertFalse(assignedTamEmails.contains("tam-inactive@mnemosyne-systems.ai"));
    }

    @Test
    @TestSecurity(user = "assoc-super@mnemosyne-systems.ai", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "assoc-super@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "assoc-super") })
    void deactivatedUsersCannotBeAddedAsParticipants() {
        ensureUser("assoc-super", "assoc-super@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("assoc-user", "assoc-user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("inactive-part2", "inactive-part2@mnemosyne-systems.ai", User.TYPE_PARTICIPANT);
        ensureDefaultCategories();

        Long companyId = ensureCompany("Assoc Inactive Part Co");
        ensureCompanyUsers(companyId, "assoc-super@mnemosyne-systems.ai", "assoc-user@mnemosyne-systems.ai",
                "inactive-part2@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);

        QuarkusTransaction.requiringNew().run(() -> {
            User inactivePart = User.find("email", "inactive-part2@mnemosyne-systems.ai").firstResult();
            inactivePart.active = false;
        });

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("email", "inactive-part2@mnemosyne-systems.ai")
                .post("/api/superuser/tickets/" + ticket.id + "/participants/add").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "assoc-tam@mnemosyne-systems.ai", roles = "tam")
    @JwtSecurity(claims = { @Claim(key = "email", value = "assoc-tam@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "assoc-tam") })
    void deactivatedUsersCannotBeAddedAsExternals() {
        ensureUser("assoc-tam", "assoc-tam@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("assoc-user2", "assoc-user2@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("inactive-ext2", "inactive-ext2@mnemosyne-systems.ai", User.TYPE_EXTERNAL);
        ensureDefaultCategories();

        Long companyId = ensureCompany("Assoc Inactive Ext Co");
        ensureCompanyUsers(companyId, "assoc-tam@mnemosyne-systems.ai", "assoc-user2@mnemosyne-systems.ai");
        QuarkusTransaction.requiringNew().run(() -> {
            Company ownerCompany = OwnerResource.findOwnerCompany();
            User inactiveExt = User.find("email", "inactive-ext2@mnemosyne-systems.ai").firstResult();
            ownerCompany.users.add(inactiveExt);
            inactiveExt.active = false;
        });
        Ticket ticket = ensureTicket(companyId);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("email", "inactive-ext2@mnemosyne-systems.ai")
                .post("/api/tam/tickets/" + ticket.id + "/externals/add").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "support1@mnemosyne-systems.ai", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void supportTicketDetailApiDoesNotAutoAssignDeactivatedTams() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam-api-active", "tam-api-active@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("tam-api-inactive", "tam-api-inactive@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();

        Long companyId = ensureCompany("Inactive API TAM Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai", "tam-api-active@mnemosyne-systems.ai",
                "tam-api-inactive@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket managed = Ticket.findById(ticket.id);
            managed.tamUsers.clear();
            User inactiveTam = User.find("email", "tam-api-inactive@mnemosyne-systems.ai").firstResult();
            inactiveTam.active = false;
        });

        RestAssured.given().get("/api/support/tickets/" + ticket.id).then().statusCode(200);

        List<String> assignedTamEmails = QuarkusTransaction.requiringNew().call(() -> {
            Ticket refreshed = Ticket.findById(ticket.id);
            return refreshed.tamUsers.stream().map(u -> u.email).toList();
        });
        Assertions.assertTrue(assignedTamEmails.contains("tam-api-active@mnemosyne-systems.ai"));
        Assertions.assertFalse(assignedTamEmails.contains("tam-api-inactive@mnemosyne-systems.ai"));
    }
}
