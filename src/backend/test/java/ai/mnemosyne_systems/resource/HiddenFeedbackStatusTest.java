/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CrossReference;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.event.Event;
import ai.mnemosyne_systems.model.event.EventConstants;
import ai.mnemosyne_systems.service.ReportService;
import ai.mnemosyne_systems.util.CurrentUser;
import io.quarkus.mailer.Mail;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class HiddenFeedbackStatusTest extends AccessTestSupport {

    private static final String WAITING = "Waiting for External Feedback";
    private static final String COMPANY = "Hidden Feedback Co";
    private static final String USER_EMAIL = "hfs-user@mnemosyne-systems.ai";
    private static final String TAM_EMAIL = "hfs-tam@mnemosyne-systems.ai";
    private static final String SUPERUSER_EMAIL = "hfs-superuser@mnemosyne-systems.ai";
    private static final String SUPPORT_EMAIL = "support1@mnemosyne-systems.ai";

    @Inject
    ReportService reportService;

    record Seeded(Long waitingId, Long referencingId) {
    }

    Seeded seed() {
        ensureUser("hfs-user", USER_EMAIL, User.TYPE_USER);
        ensureUser("hfs-tam", TAM_EMAIL, User.TYPE_TAM);
        ensureUser("hfs-superuser", SUPERUSER_EMAIL, User.TYPE_SUPERUSER);
        Long companyId = ensureCompany(COMPANY);
        ensureCompanyUsers(companyId, USER_EMAIL, TAM_EMAIL, SUPERUSER_EMAIL);
        Seeded seeded = seedTickets(companyId);
        reportService.invalidateAll();
        return seeded;
    }

    @Transactional
    Seeded seedTickets(Long companyId) {
        Ticket waiting = Ticket.find("title", "Hidden feedback waiting").firstResult();
        if (waiting != null) {
            Ticket referencing = Ticket.find("title", "Hidden feedback referencing").firstResult();
            return new Seeded(waiting.id, referencing.id);
        }
        waiting = ticket(companyId, "Hidden feedback waiting", WAITING);
        Ticket referencing = ticket(companyId, "Hidden feedback referencing", "Assigned");

        Message message = new Message();
        message.ticket = referencing;
        message.body = "See #" + waiting.name;
        message.date = LocalDateTime.now();
        message.isPublic = true;
        message.author = User.find("email", SUPPORT_EMAIL).firstResult();
        message.persist();

        CrossReference reference = new CrossReference();
        reference.sourceMessage = message;
        reference.sourceTicket = referencing;
        reference.targetType = "ticket";
        reference.targetId = waiting.id;
        reference.createdAt = LocalDateTime.now();
        reference.persist();

        statusEvent(waiting, "IN PROGRESS");
        statusEvent(waiting, "WAITING FOR EXTERNAL FEEDBACK");
        return new Seeded(waiting.id, referencing.id);
    }

    private Ticket ticket(Long companyId, String title, String status) {
        Company company = Company.findById(companyId);
        Ticket ticket = new Ticket();
        ticket.name = Ticket.nextName(company);
        ticket.title = title;
        ticket.status = status;
        ticket.company = company;
        ticket.requester = User.find("email", USER_EMAIL).firstResult();
        ticket.supportUsers.add(User.find("email", SUPPORT_EMAIL).firstResult());
        ticket.tamUsers.add(User.find("email", TAM_EMAIL).firstResult());
        ticket.persist();
        return ticket;
    }

    private void statusEvent(Ticket ticket, String value) {
        Event event = new Event();
        event.key = ticket.id;
        event.eventType = EventConstants.TICKET_STATUS_CHANGED;
        event.eventValue = value;
        event.companyId = ticket.company.id;
        event.persist();
    }

    private void assertReferencesShow(String path, Seeded seeded, String status) {
        List<Map<String, Object>> references = RestAssured.given().get(path + seeded.referencingId() + "/references")
                .then().statusCode(200).extract().path("references");
        Assertions.assertEquals(status,
                references.stream()
                        .filter(entry -> seeded.waitingId().equals(((Number) entry.get("ticketId")).longValue()))
                        .findFirst().orElseThrow().get("status"));
    }

    private List<String> timeline(String path, Long ticketId) {
        return RestAssured.given().get(path + ticketId).then().statusCode(200).extract().path("events.action");
    }

    private void assertCustomerTimeline(String path, Seeded seeded) {
        List<String> actions = timeline(path, seeded.waitingId());
        Assertions.assertFalse(actions.contains("WAITING FOR EXTERNAL FEEDBACK"));
        Assertions.assertEquals(1, actions.stream().filter("IN PROGRESS"::equals).count());
    }

    private String reportStatusLabels() {
        List<String> labels = RestAssured.given().get("/api/reports").then().statusCode(200).extract()
                .path("status.label");
        return String.join("|", labels);
    }

    @Test
    @TestSecurity(user = "hfs-user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = USER_EMAIL), @Claim(key = "sub", value = "hfs-user") })
    void userSeesInProgress() {
        Seeded seeded = seed();
        assertReferencesShow("/api/user/tickets/", seeded, "In Progress");
        assertCustomerTimeline("/api/user/tickets/", seeded);
        RestAssured.given().get("/api/user/tickets/" + seeded.waitingId()).then().statusCode(200).body("displayStatus",
                Matchers.equalTo("In Progress"));
    }

    @Test
    @TestSecurity(user = "hfs-tam", roles = "tam")
    @JwtSecurity(claims = { @Claim(key = "email", value = TAM_EMAIL), @Claim(key = "sub", value = "hfs-tam") })
    void tamSeesInProgress() {
        Seeded seeded = seed();
        assertReferencesShow("/api/user/tickets/", seeded, "In Progress");
        assertCustomerTimeline("/api/user/tickets/", seeded);
        String feed = RestAssured.given().get("/rss/tam").then().statusCode(200).extract().asString();
        Assertions.assertTrue(feed.contains("Status: In Progress"));
        Assertions.assertFalse(feed.contains(WAITING));
        String labels = reportStatusLabels();
        Assertions.assertTrue(labels.contains("In Progress"));
        Assertions.assertFalse(labels.contains(WAITING));
    }

    @Test
    @TestSecurity(user = "hfs-superuser", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPERUSER_EMAIL),
            @Claim(key = "sub", value = "hfs-superuser") })
    void superuserSeesInProgress() {
        Seeded seeded = seed();
        assertReferencesShow("/api/superuser/tickets/", seeded, "In Progress");
        assertCustomerTimeline("/api/superuser/tickets/", seeded);
        String feed = RestAssured.given().get("/rss/superuser").then().statusCode(200).extract().asString();
        Assertions.assertTrue(feed.contains("Status: In Progress"));
        Assertions.assertFalse(feed.contains(WAITING));
        String labels = reportStatusLabels();
        Assertions.assertTrue(labels.contains("In Progress"));
        Assertions.assertFalse(labels.contains(WAITING));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPPORT_EMAIL), @Claim(key = "sub", value = "support1") })
    void supportSeesRealStatus() {
        Seeded seeded = seed();
        assertReferencesShow("/api/support/tickets/", seeded, WAITING);
        List<String> actions = timeline("/api/support/tickets/", seeded.waitingId());
        Assertions.assertTrue(actions.contains("WAITING FOR EXTERNAL FEEDBACK"));
        Assertions.assertTrue(actions.contains("IN PROGRESS"));
        String feed = RestAssured.given().get("/rss/support").then().statusCode(200).extract().asString();
        Assertions.assertTrue(feed.contains("Status: " + WAITING));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin") })
    void adminReportShowsRealStatus() {
        seed();
        Assertions.assertTrue(reportStatusLabels().contains(WAITING));
    }

    @Test
    void statusMailHidesInvisibleChangeFromCustomers() {
        Seeded seeded = seed();
        mailbox.clear();
        notifyStatusChange(seeded.waitingId(), "In Progress");
        Assertions.assertTrue(mailbox.getMailsSentTo(USER_EMAIL).isEmpty());
        Mail supportMail = latestMailTo(SUPPORT_EMAIL);
        Assertions.assertTrue(supportMail.getText().contains("Status: " + WAITING));

        mailbox.clear();
        notifyStatusChange(seeded.waitingId(), "Assigned");
        Mail customerMail = latestMailTo(USER_EMAIL);
        Assertions.assertTrue(customerMail.getText().contains("Status: In Progress"));
        Assertions.assertFalse(customerMail.getText().contains(WAITING));
        Assertions.assertFalse(customerMail.getHtml().contains(WAITING));
    }

    @Transactional
    void notifyStatusChange(Long ticketId, String previousStatus) {
        Ticket ticket = Ticket.findById(ticketId);
        ticketEmailService.notifyStatusChange(ticket, previousStatus, User.find("email", SUPPORT_EMAIL).firstResult());
    }

    /** A token whose email matches an existing account but is not verified, so provisioning links nothing. */
    static class UnverifiedCurrentUser extends CurrentUser {
        @Override
        public User get() {
            return null;
        }

        @Override
        public User getOrNull() {
            return null;
        }

        @Override
        public boolean isEmailUnverified() {
            return true;
        }

        @Override
        public boolean isAnonymous() {
            return false;
        }
    }

    @Test
    @TestSecurity(user = "hfs-unverified", roles = "user")
    void unverifiedEmailGetsForbiddenJson() {
        QuarkusMock.installMockForType(new UnverifiedCurrentUser(), CurrentUser.class);
        RestAssured.given().get("/api/user/tickets").then().statusCode(403).contentType("application/json")
                .body("error", Matchers.equalTo("email_unverified"))
                .body("message", Matchers.containsString("not verified"));
        RestAssured.given().get("/api/app/session").then().statusCode(200)
                .body("authenticated", Matchers.equalTo(false)).body("emailUnverified", Matchers.equalTo(true));
    }
}
