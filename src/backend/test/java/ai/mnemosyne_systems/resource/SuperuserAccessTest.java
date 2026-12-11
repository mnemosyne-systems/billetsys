/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Article;
import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Country;
import ai.mnemosyne_systems.model.Entitlement;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Level;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.Timezone;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.service.MailboxPollingService;
import ai.mnemosyne_systems.service.TicketEmailService;
import ai.mnemosyne_systems.util.AuthHelper;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.hibernate.orm.panache.Panache;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.transaction.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;

@QuarkusTest
class SuperuserAccessTest extends AccessTestSupport {

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserCanAccessCompanyScopedPages() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        Entitlement createPageEntitlement = ensureEntitlement("Superuser Create Versions",
                "Superuser create version list");
        ensureVersion(createPageEntitlement, "7.7.7", java.time.LocalDate.of(2024, 7, 1));
        Long companyId = ensureCompany("Superuser Co");
        Long otherCompanyId = ensureCompany("Other Superuser Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        ai.mnemosyne_systems.model.Ticket superuserTicket = ensureTicket(companyId);
        ensureMessage(superuserTicket, "Superuser ticket message");
        ai.mnemosyne_systems.model.Ticket otherCompanyTicket = ensureTicket(otherCompanyId);

        RestAssured.given().redirects().follow(false).get("/").then().statusCode(303).header("Location", "/");

        RestAssured.given().redirects().follow(false).get("/superuser").then().statusCode(303).header("Location",
                Matchers.endsWith("/superuser/tickets"));
        RestAssured.given().redirects().follow(false).get("/superuser/tickets/create").then().statusCode(303)
                .header("Location", Matchers.endsWith("/superuser/tickets/new"));
        RestAssured.given().get("/api/superuser/tickets/bootstrap").then().statusCode(200)
                .body("submitPath", Matchers.equalTo("/superuser/tickets"))
                .body("defaultAffectsVersion.name", Matchers.equalTo("1.0.0"));
        User creatingSuperuser = User.find("email", "superuser1@mnemosyne-systems.ai").firstResult();
        CompanyEntitlement superuserCreateEntitlement = CompanyEntitlement
                .find("company.id = ?1 order by id asc", companyId).firstResult();
        Assertions.assertNotNull(superuserCreateEntitlement);
        Version superuserCreateVersion = Version
                .find("entitlement = ?1 order by date asc, id asc", superuserCreateEntitlement.entitlement)
                .firstResult();
        Assertions.assertNotNull(superuserCreateVersion);
        String superuserCreateMessage = "Superuser create redirect coverage";
        String superuserCreateRedirect = RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "Superuser create redirect title").multiPart("message", superuserCreateMessage)
                .multiPart("companyId", companyId).multiPart("companyEntitlementId", superuserCreateEntitlement.id)
                .multiPart("categoryId", Category.findDefault().id)
                .multiPart("affectsVersionId", superuserCreateVersion.id).post("/superuser/tickets").then()
                .statusCode(303).extract().header("Location");
        Message createdSuperuserMessage = Message.find("body", superuserCreateMessage).firstResult();
        Assertions.assertNotNull(createdSuperuserMessage);
        Ticket createdSuperuserTicket = createdSuperuserMessage.ticket;
        Assertions.assertNotNull(createdSuperuserTicket);
        Assertions.assertNotNull(createdSuperuserTicket.affectsVersion);
        Assertions.assertEquals(superuserCreateVersion.id, createdSuperuserTicket.affectsVersion.id);
        Assertions.assertTrue(superuserCreateRedirect.endsWith("/superuser/tickets/" + createdSuperuserTicket.id));

        Version otherSuperuserEntitlementVersion = Version
                .find("entitlement != ?1 order by date asc, id asc", superuserCreateEntitlement.entitlement)
                .firstResult();
        Assertions.assertNotNull(otherSuperuserEntitlementVersion);
        RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "Superuser create invalid version title")
                .multiPart("message", "Invalid version test").multiPart("companyId", companyId)
                .multiPart("companyEntitlementId", superuserCreateEntitlement.id)
                .multiPart("categoryId", Category.findDefault().id)
                .multiPart("affectsVersionId", otherSuperuserEntitlementVersion.id).post("/superuser/tickets").then()
                .statusCode(400);

        RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "Superuser create missing version title")
                .multiPart("message", "Missing version test").multiPart("companyId", companyId)
                .multiPart("companyEntitlementId", superuserCreateEntitlement.id)
                .multiPart("categoryId", Category.findDefault().id).post("/superuser/tickets").then().statusCode(400);

        RestAssured.given().redirects().follow(false).get("/superuser/users/" + companyId).then().statusCode(303)
                .header("Location", Matchers.endsWith("/superuser/users?companyId=" + companyId));
        RestAssured.given().queryParam("companyId", companyId).get("/api/superuser/users").then().statusCode(200)
                .body("title", Matchers.equalTo("Users"))
                .body("selectedCompanyId", Matchers.equalTo(companyId.intValue()))
                .body("items.username", Matchers.hasItems("superuser1", "tam1"));

        RestAssured.given().redirects().follow(false).get("/reports/superuser").then().statusCode(303)
                .header("Location", Matchers.endsWith("/reports"));
        RestAssured.given().get("/api/reports").then().statusCode(200).body("role", Matchers.equalTo("superuser"))
                .body("showCompanyFilter", Matchers.equalTo(false)).body("selectedCompanyId", Matchers.notNullValue())
                .body("companyName", Matchers.not("All"));

        RestAssured.given().get("/rss/superuser").then().statusCode(200)
                .contentType(Matchers.containsString("application/rss+xml"))
                .body(Matchers.containsString("Superuser tickets feed"));

        Long ticketId = superuserTicket == null ? null : superuserTicket.id;
        RestAssured.given().redirects().follow(false).get("/superuser/tickets/" + ticketId).then().statusCode(303)
                .header("Location", Matchers.endsWith("/superuser/tickets/" + ticketId));
        RestAssured.given().get("/api/superuser/tickets/" + ticketId).then().statusCode(200)
                .body("title", Matchers.equalTo(superuserTicket.displayTitle()))
                .body("secondaryUsersLabel", Matchers.equalTo("Superusers"))
                .body("secondaryUsers.username", Matchers.hasItem("superuser1"))
                .body("supportUsers.username", Matchers.hasItem("support1"))
                .body("editableResolvedVersion", Matchers.equalTo(true))
                .body("exportPath", Matchers.equalTo("/tickets/export/" + ticketId));

        RestAssured.given().redirects().follow(false).get("/tickets/" + ticketId).then().statusCode(303)
                .header("Location", Matchers.endsWith("/superuser/tickets/" + ticketId));
        RestAssured.given().queryParam("pageSize", 100).get("/api/superuser/tickets").then().statusCode(200)
                .body("items.name", Matchers.hasItem(superuserTicket.name))
                .body("items.name", Matchers.not(Matchers.hasItem(otherCompanyTicket.name)));

        RestAssured.given().redirects().follow(false).get("/superuser/companies/" + otherCompanyId).then()
                .statusCode(303).header("Location", Matchers.endsWith("/"));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserReferencesAreLimitedToOwnCompanies() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        Long companyId = ensureCompany("Superuser Refs Co");
        Long otherCompanyId = ensureCompany("Other Superuser Refs Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai");
        Ticket ownTicket = ensureTicket(companyId);
        Ticket otherTicket = ensureTicket(otherCompanyId);
        Message otherMessage = ensureMessageWithBody(otherTicket, "See #[" + ownTicket.id + "]");
        addTicketReference(otherMessage, ownTicket.id);

        RestAssured.given().get("/api/superuser/tickets/" + otherTicket.id + "/references").then().statusCode(404);
        RestAssured.given().get("/api/superuser/tickets/" + ownTicket.id + "/references").then().statusCode(200)
                .body("referencedBy.ticketId", Matchers.not(Matchers.hasItem(otherTicket.id.intValue())));
    }

    @Transactional
    void addTicketReference(Message message, Long targetId) {
        ai.mnemosyne_systems.model.CrossReference ref = new ai.mnemosyne_systems.model.CrossReference();
        ref.sourceMessage = Message.findById(message.id);
        ref.sourceTicket = ref.sourceMessage.ticket;
        ref.targetType = "ticket";
        ref.targetId = targetId;
        ref.createdAt = java.time.LocalDateTime.now();
        ref.persist();
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserReplyUsesLatestPendingMessageForTicketSlaColor() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Superuser SLA Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        Level urgent = ensureLevel("Normal", "Immediate response", 1, "Red");
        setTicketSupportLevel(ticket.id, urgent.id);
        ensureTimedMessage(ticket, "Initial superuser message", "superuser1@mnemosyne-systems.ai",
                java.time.LocalDateTime.now().minusMinutes(10));

        RestAssured.given().queryParam("pageSize", 100).get("/api/superuser/tickets").then().statusCode(200)
                .body("items.find { it.id == " + ticket.id + " }.slaColor", Matchers.equalTo("Red"));

        RestAssured.given().redirects().follow(false).multiPart("body", "Follow-up from superuser")
                .post("/superuser/tickets/" + ticket.id + "/messages").then().statusCode(303);

        RestAssured.given().queryParam("pageSize", 100).get("/api/superuser/tickets").then().statusCode(200)
                .body("items.find { it.id == " + ticket.id + " }.slaColor", Matchers.equalTo("White"));

        ensureTimedMessage(ticket, "Support follow-up", "support1@mnemosyne-systems.ai",
                java.time.LocalDateTime.now().minusMinutes(1));

        RestAssured.given().queryParam("pageSize", 100).get("/api/superuser/tickets").then().statusCode(200)
                .body("items.find { it.id == " + ticket.id + " }.slaColor", Matchers.equalTo("White"));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserTicketSearchMatchesVisibleMessagesOnly() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        Long companyId = ensureCompany("Superuser Search Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai");
        Ticket visibleTicket = ensureTicket(companyId);
        String visibleBody = "superuser-visible-search-" + System.nanoTime();
        ensureMessageWithBody(visibleTicket, visibleBody);

        RestAssured.given().queryParam("q", visibleBody).get("/api/superuser/tickets").then().statusCode(200)
                .body("searchTerm", Matchers.equalTo(visibleBody))
                .body("items.name", Matchers.hasItem(visibleTicket.name));

        RestAssured.given().queryParam("q", "superuser-search-no-match").get("/api/superuser/tickets").then()
                .statusCode(200).body("items.size()", Matchers.equalTo(0));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void reactAppSessionReturnsSuperuserTicketLink() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        setInstallationUse24HourClock(false);

        RestAssured.given().get("/api/app/session").then().statusCode(200).body("role", Matchers.equalTo("superuser"))
                .body("navigation.href", Matchers.hasItem("/superuser/tickets"))
                .body("installationUse24HourClock", Matchers.equalTo(false));
    }

    @Test
    @TestSecurity(user = "superuser-json", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser-json@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser-json") })
    void reactSuperuserMutationsReturnJsonRedirects() {
        ensureUser("superuser-json", "superuser-json@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Superuser Json Co");
        ensureCompanyUsers(companyId, "superuser-json@mnemosyne-systems.ai");
        Entitlement entitlement = ensureEntitlement("Superuser Json Entitlement", "Superuser json detail");
        Version version = ensureVersion(entitlement, "11.0.0", java.time.LocalDate.of(2026, 3, 1));
        CompanyEntitlement entry = ensureCompanyEntitlement(companyId, entitlement);
        Assertions.assertNotNull(entry);
        Assertions.assertNotNull(version);

        String redirectTo = RestAssured.given().header("X-Billetsys-Client", "react").multiPart("status", "Open")
                .multiPart("title", "Superuser json redirect title")
                .multiPart("message", "Superuser json redirect create").multiPart("companyId", companyId)
                .multiPart("companyEntitlementId", entry.id).multiPart("categoryId", Category.findDefault().id)
                .multiPart("affectsVersionId", version.id).post("/superuser/tickets").then().statusCode(200)
                .body("redirectTo", Matchers.matchesPattern("/superuser/tickets/\\d+")).extract().path("redirectTo");
        Long createdTicketId = Long.valueOf(redirectTo.substring(redirectTo.lastIndexOf('/') + 1));

        RestAssured.given().header("X-Billetsys-Client", "react").contentType(ContentType.URLENC)
                .formParam("title", "Superuser json redirect title").formParam("affectsVersionId", version.id)
                .post("/superuser/tickets/" + createdTicketId).then().statusCode(200)
                .body("redirectTo", Matchers.equalTo("/superuser/tickets/" + createdTicketId));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserCanToggleCompanyUserActiveStatus() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("su-toggle-target", "su-toggle-target@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Superuser Toggle Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "su-toggle-target@mnemosyne-systems.ai");
        setUserActive("su-toggle-target@mnemosyne-systems.ai", true);
        User target = User.find("email", "su-toggle-target@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(target);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).formParam("active", "false")
                .post("/api/superuser/users/" + target.id + "/active").then().statusCode(303);
        RestAssured.given().get("/api/superuser/user-profiles/" + target.id).then().statusCode(200).body("active",
                Matchers.equalTo(false));

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).formParam("active", "true")
                .post("/api/superuser/users/" + target.id + "/active").then().statusCode(303);
        RestAssured.given().get("/api/superuser/user-profiles/" + target.id).then().statusCode(200).body("active",
                Matchers.equalTo(true));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserCannotToggleOwnActiveStatus() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        Long companyId = ensureCompany("Superuser Toggle Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai");
        User superuser = User.find("email", "superuser1@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(superuser);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).formParam("active", "false")
                .post("/api/superuser/users/" + superuser.id + "/active").then().statusCode(400);
        Assertions.assertTrue(refreshedUser(superuser.id).active);
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserCannotTogglePrivilegedAccount() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("su-priv-peer", "su-priv-peer@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        Long companyId = ensureCompany("Superuser Toggle Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "su-priv-peer@mnemosyne-systems.ai");
        setUserActive("su-priv-peer@mnemosyne-systems.ai", true);
        User target = User.find("email", "su-priv-peer@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(target);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).formParam("active", "false")
                .post("/api/superuser/users/" + target.id + "/active").then().statusCode(404);
        Assertions.assertTrue(refreshedUser(target.id).active);
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserCannotToggleUserOutsideOwnCompany() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("su-outsider", "su-outsider@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Superuser Toggle Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai");
        Long otherCompanyId = ensureCompany("Superuser Other Co");
        ensureCompanyUsers(otherCompanyId, "su-outsider@mnemosyne-systems.ai");
        setUserActive("su-outsider@mnemosyne-systems.ai", true);
        User target = User.find("email", "su-outsider@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(target);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).formParam("active", "false")
                .post("/api/superuser/users/" + target.id + "/active").then().statusCode(404);
        Assertions.assertTrue(refreshedUser(target.id).active);
    }

    @Test
    @TestSecurity(user = "superuser1", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void superuserToggleRequiresActiveParam() {
        ensureUser("superuser1", "superuser1@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureUser("su-param-target", "su-param-target@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Superuser Toggle Co");
        ensureCompanyUsers(companyId, "superuser1@mnemosyne-systems.ai", "su-param-target@mnemosyne-systems.ai");
        setUserActive("su-param-target@mnemosyne-systems.ai", true);
        User target = User.find("email", "su-param-target@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(target);

        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC)
                .post("/api/superuser/users/" + target.id + "/active").then().statusCode(400);
        Assertions.assertTrue(refreshedUser(target.id).active);
    }

}
