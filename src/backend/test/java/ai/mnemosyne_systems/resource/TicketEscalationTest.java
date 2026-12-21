/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.Installation;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketEscalation;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.UserAvailability;
import ai.mnemosyne_systems.model.event.Event;
import ai.mnemosyne_systems.model.event.EventConstants;
import ai.mnemosyne_systems.service.EventService;
import ai.mnemosyne_systems.service.ReportService;
import ai.mnemosyne_systems.service.TicketAutoEscalateService;
import ai.mnemosyne_systems.service.TicketEscalationService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TicketEscalationTest extends AccessTestSupport {

    private static final String ENGINEERING = "engineering@mnemosyne-systems.ai";

    @Inject
    TicketEscalationService escalationService;

    @Inject
    TicketAutoEscalateService autoEscalateService;

    @Inject
    EventService eventService;

    @Inject
    ReportService reportService;

    private Long companyId;

    @BeforeEach
    void prepare() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        companyId = ensureCompany("Escalation " + System.nanoTime());
        reset(ENGINEERING);
        mailbox.clear();
    }

    @AfterEach
    void cleanUp() {
        reset(null);
        // Other tests only read the first page of tickets of the shared test user.
        QuarkusTransaction.requiringNew()
                .run(() -> Ticket.<Ticket> list("company.id", companyId).forEach(ticket -> ticket.delete()));
    }

    private void reset(String engineeringEmail) {
        QuarkusTransaction.requiringNew().run(() -> {
            User.<User> listAll().forEach(user -> user.supportTiers.clear());
            Installation installation = installation();
            installation.engineeringEmail = engineeringEmail;
            installation.autoEscalate = false;
            installation.autoEscalateHours = null;
            installation.autoEscalateSince = null;
        });
    }

    private Installation installation() {
        Installation installation = Installation.find("singletonKey", "installation").firstResult();
        if (installation == null) {
            installation = new Installation();
            installation.company = Company.find("order by id asc").firstResult();
            installation.name = installation.company.name;
            installation.persist();
        }
        return installation;
    }

    private Long support(String name, Integer... tiers) {
        String email = name + System.nanoTime() + "@mnemosyne-systems.ai";
        ensureUser(email.substring(0, email.indexOf('@')), email, User.TYPE_SUPPORT);
        return QuarkusTransaction.requiringNew().call(() -> {
            User user = User.find("email", email).firstResult();
            user.supportTiers.addAll(List.of(tiers));
            return user.id;
        });
    }

    private Long ticket(Category category, String status, Long... supportIds) {
        Long id = ensureTicket(companyId).id;
        QuarkusTransaction.requiringNew().run(() -> {
            Ticket ticket = Ticket.findById(id);
            ticket.category = category;
            ticket.status = status;
            ticket.supportUsers.clear();
            for (Long supportId : supportIds) {
                ticket.supportUsers.add(User.findById(supportId));
            }
        });
        return id;
    }

    private void message(Long ticketId, String body, LocalDateTime at) {
        QuarkusTransaction.requiringNew().run(() -> {
            Message message = new Message();
            message.ticket = Ticket.findById(ticketId);
            message.body = body;
            message.date = at;
            message.persist();
        });
    }

    private void opened(Long ticketId, LocalDateTime at) {
        QuarkusTransaction.requiringNew().run(() -> {
            Event event = new Event();
            event.key = ticketId;
            event.eventType = EventConstants.TICKET_OPENED;
            event.eventValue = "Ticket opened";
            event.persistAndFlush();
            Event.update("createdAt = ?1 where id = ?2", at, event.id);
        });
    }

    private void moved(Long ticketId, int from, int to, LocalDateTime at) {
        QuarkusTransaction.requiringNew().run(() -> {
            TicketEscalation escalation = new TicketEscalation();
            escalation.ticket = Ticket.findById(ticketId);
            escalation.fromTier = from;
            escalation.toTier = to;
            escalation.createdAt = at;
            escalation.persist();
            escalation.ticket.supportTier = Math.min(to, User.MAX_SUPPORT_TIER);
        });
    }

    private ValidatableResponse change(String action, Long ticketId, int tier) {
        return RestAssured.given().contentType(ContentType.URLENC).formParam("tier", tier)
                .post("/api/ticket-escalations/" + ticketId + "/" + action).then();
    }

    private List<Long> assigned(Long ticketId) {
        return QuarkusTransaction.requiringNew()
                .call(() -> Ticket.<Ticket> findById(ticketId).supportUsers.stream().map(user -> user.id).toList());
    }

    private int tier(Long ticketId) {
        return QuarkusTransaction.requiringNew().call(() -> Ticket.<Ticket> findById(ticketId).currentSupportTier());
    }

    private String email(Long userId) {
        return QuarkusTransaction.requiringNew().call(() -> User.<User> findById(userId).email);
    }

    private Long pickedForTier2(Category category) {
        Long ticketId = ticket(category, "Assigned", support("first", 1));
        change("escalate", ticketId, 1).statusCode(200);
        List<Long> users = assigned(ticketId);
        Assertions.assertEquals(1, users.size());
        return users.get(0);
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void escalatesThroughTheTiersToEngineeringAndBack() {
        Long first = support("first", 1);
        Long second = support("second", 2);
        Long third = support("third", 3);
        Long ticketId = ticket(null, "Assigned", first);
        message(ticketId, "The server is down", LocalDateTime.now());

        RestAssured.given().get("/api/ticket-escalations/" + ticketId).then().statusCode(200)
                .body("tier", Matchers.equalTo(1)).body("canEscalate", Matchers.equalTo(true))
                .body("canDeescalate", Matchers.equalTo(false));

        change("escalate", ticketId, 1).statusCode(200).body("tier", Matchers.equalTo(2));
        Assertions.assertEquals(List.of(second), assigned(ticketId));
        Assertions.assertEquals(1, mailbox.getMailsSentTo(email(second)).size());
        Assertions
                .assertTrue(mailbox.getMailsSentTo(email(second)).get(0).getSubject().endsWith("Escalated to tier 2"));
        Assertions.assertEquals(0, mailbox.getMailsSentTo(email(first)).size());

        change("escalate", ticketId, 2).statusCode(200).body("tier", Matchers.equalTo(3));
        Assertions.assertEquals(List.of(third), assigned(ticketId));
        Assertions.assertEquals(0, mailbox.getMailsSentTo(ENGINEERING).size());

        change("escalate", ticketId, 3).statusCode(200).body("tier", Matchers.equalTo(3))
                .body("engineeringNotified", Matchers.equalTo(true)).body("canEscalate", Matchers.equalTo(false));
        Assertions.assertEquals(List.of(third), assigned(ticketId));
        Assertions.assertEquals(1, mailbox.getMailsSentTo(ENGINEERING).size());
        Assertions.assertTrue(mailbox.getMailsSentTo(ENGINEERING).get(0).getText().contains("The server is down"));
        Assertions.assertTrue(mailbox.getMailsSentTo(ENGINEERING).get(0).getHtml().contains("The server is down"));

        change("escalate", ticketId, 3).statusCode(409).body(Matchers.equalTo("Engineering is already notified"));
        Assertions.assertEquals(1, mailbox.getMailsSentTo(ENGINEERING).size());

        // A less busy person at tier 2 must not win over the one who had the ticket.
        Long other = support("other", 2);
        ticket(null, "Assigned", second);
        change("deescalate", ticketId, 3).statusCode(200).body("tier", Matchers.equalTo(2)).body("engineeringNotified",
                Matchers.equalTo(false));
        Assertions.assertEquals(List.of(second), assigned(ticketId));
        Assertions.assertFalse(assigned(ticketId).contains(other));
        change("deescalate", ticketId, 2).statusCode(200).body("tier", Matchers.equalTo(1));
        Assertions.assertEquals(List.of(first), assigned(ticketId));
        change("deescalate", ticketId, 1).statusCode(409);

        List<Long> types = Event.<Event> list("key = ?1 order by id", ticketId).stream().map(event -> event.eventType)
                .filter(type -> type >= EventConstants.TICKET_TIER_ESCALATED
                        && type <= EventConstants.TICKET_ENGINEERING_NOTIFIED)
                .toList();
        Assertions.assertEquals(List.of(18L, 18L, 20L, 19L, 19L), types);
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void keepsAPersonWhoHasTheNextTier() {
        Long both = support("both", 1, 2);
        Long first = support("first", 1);
        support("second", 2);
        Long ticketId = ticket(null, "Assigned", both, first);

        change("escalate", ticketId, 1).statusCode(200);

        Assertions.assertEquals(List.of(both), assigned(ticketId));
        Assertions.assertEquals(0, mailbox.getMailsSentTo(email(both)).size());
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void refusesAStaleTierAndInactiveTickets() {
        support("second", 2);
        support("third", 3);
        Long ticketId = ticket(null, "Assigned", support("first", 1));

        change("escalate", ticketId, 1).statusCode(200);
        change("escalate", ticketId, 1).statusCode(409).body(Matchers.equalTo("The ticket is now at tier 2"));
        Assertions.assertEquals(2, tier(ticketId));

        setTicketStatus(ticketId, "Closed");
        change("escalate", ticketId, 2).statusCode(409).body(Matchers.equalTo("Ticket is closed"));
        RestAssured.given().get("/api/ticket-escalations/" + ticketId).then().statusCode(200)
                .body("canEscalate", Matchers.equalTo(false)).body("canDeescalate", Matchers.equalTo(false));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void changesNothingWhenNobodyCanTakeTheTicket() {
        Long first = support("first", 1);
        Long inactive = support("inactive", 2);
        setUserActive(email(inactive), false);
        Long ticketId = ticket(null, "Assigned", first);

        change("escalate", ticketId, 1).statusCode(409).body(Matchers.equalTo("No support person has tier 2"));
        Assertions.assertEquals(1, tier(ticketId));
        Assertions.assertEquals(List.of(first), assigned(ticketId));

        reset(null);
        moved(ticketId, 2, 3, LocalDateTime.now());
        change("escalate", ticketId, 3).statusCode(409).body(Matchers.equalTo("No Engineering email is configured"));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void picksTheLeastBusyPersonWhoIsNotAway() {
        Long away = support("away", 2);
        Long busy = support("busy", 2);
        Long free = support("free", 2);
        ticket(null, "In Progress", busy);
        ticket(null, "Resolved", free);
        ticket(null, "Closed", free);
        QuarkusTransaction.requiringNew().run(() -> {
            UserAvailability entry = new UserAvailability();
            entry.user = User.findById(away);
            entry.startDate = LocalDate.now().minusDays(1);
            entry.endDate = LocalDate.now().plusDays(1);
            entry.scope = UserAvailability.SCOPE_PERSONAL;
            entry.persist();
        });

        Assertions.assertEquals(free, pickedForTier2(null));

        setUserActive(email(busy), false);
        setUserActive(email(free), false);
        Assertions.assertEquals(away, pickedForTier2(null), "Everybody else is gone");
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void prefersExpertiseUnlessThePersonIsMuchBusier() {
        Category area = ensureCategory("Escalation area " + System.nanoTime(), "Area", false);
        Category otherArea = ensureCategory("Escalation other " + System.nanoTime(), "Other", false);
        Long free = support("free", 2);
        Long expert = support("expert", 2);
        ticket(area, "Closed", expert);
        ticket(otherArea, "Closed", free);
        ticket(otherArea, "Closed", free);
        ticket(null, "Assigned", expert);

        // The expert has one open ticket more, then two, then three.
        Assertions.assertEquals(expert, pickedForTier2(area));
        Assertions.assertEquals(expert, pickedForTier2(area));
        Assertions.assertEquals(free, pickedForTier2(area));
        Assertions.assertEquals(free, pickedForTier2(null), "No category, so only the load counts");
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void escalatesAnUnassignedTicketToTheActorWhoHasTheTier() {
        support("second", 2);
        Long self = QuarkusTransaction.requiringNew().call(() -> {
            User user = User.find("email", "support1@mnemosyne-systems.ai").firstResult();
            user.supportTiers.addAll(List.of(1, 2));
            return user.id;
        });
        Long ticketId = ticket(null, "Open");

        change("escalate", ticketId, 1).statusCode(200);

        Assertions.assertEquals(List.of(self), assigned(ticketId));
        Assertions.assertEquals("Assigned",
                QuarkusTransaction.requiringNew().call(() -> Ticket.<Ticket> findById(ticketId).status));
    }

    @Test
    @TestSecurity(user = "tam1", roles = "tam")
    @JwtSecurity(claims = { @Claim(key = "email", value = "tam1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "tam1") })
    void tamEscalatesOnlyTicketsOfOwnCompanies() {
        support("second", 2);
        Long ticketId = ticket(null, "Assigned", support("first", 1));

        change("escalate", ticketId, 1).statusCode(404);
        RestAssured.given().get("/api/ticket-escalations/" + ticketId).then().statusCode(404);
        Assertions.assertEquals(1, tier(ticketId));

        ensureCompanyUsers(companyId, "tam1@mnemosyne-systems.ai");
        change("escalate", ticketId, 1).statusCode(200).body("tier", Matchers.equalTo(2));
        change("deescalate", ticketId, 2).statusCode(200).body("tier", Matchers.equalTo(1));
    }

    @Test
    @TestSecurity(user = "superuser1", roles = { "superuser", "user", "admin" })
    @JwtSecurity(claims = { @Claim(key = "email", value = "superuser1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "superuser1") })
    void customersCannotChangeOrSeeTheTiers() {
        support("second", 2);
        Long ticketId = ticket(null, "Assigned", support("first", 1));
        change("escalate", ticketId, 1).statusCode(403);

        QuarkusTransaction.requiringNew().run(() -> escalationService.escalate(Ticket.findById(ticketId), null, false));
        Assertions.assertFalse(sees(ticketId, User.TYPE_USER));
        Assertions.assertFalse(sees(ticketId, User.TYPE_SUPERUSER));
        Assertions.assertTrue(sees(ticketId, User.TYPE_TAM));
        Assertions.assertTrue(sees(ticketId, User.TYPE_SUPPORT));
    }

    private boolean sees(Long ticketId, String type) {
        User viewer = new User();
        viewer.type = type;
        return eventService.getTicketTimeline(ticketId, viewer).stream()
                .anyMatch(event -> event.eventType == EventConstants.TICKET_TIER_ESCALATED);
    }

    private void enableAutoEscalate(int hours, LocalDateTime since) {
        QuarkusTransaction.requiringNew().run(() -> {
            Installation installation = installation();
            installation.autoEscalate = true;
            installation.autoEscalateHours = hours;
            installation.autoEscalateSince = since;
        });
    }

    @Test
    void autoEscalatesTicketsThatAreDue() {
        Long second = support("second", 2);
        support("third", 3);
        LocalDateTime now = LocalDateTime.now();
        // Far beyond the age of the sample tickets, so only tickets from this test are due.
        int hours = 24 * 365 * 5;
        LocalDateTime old = now.minusHours(hours + 10);
        LocalDateTime recent = now.minusHours(hours - 10);
        Long due = ticket(null, "Assigned", support("first", 1));
        opened(due, old);
        Long withoutEvent = ticket(null, "Assigned", support("first", 1));
        message(withoutEvent, "No opened event", old);
        Long tooNew = ticket(null, "Assigned", support("first", 1));
        opened(tooNew, recent);
        Long justMoved = ticket(null, "Assigned", second);
        opened(justMoved, old);
        moved(justMoved, 1, 2, recent);
        Long waiting = ticket(null, "Waiting for External Feedback", support("first", 1));
        opened(waiting, old);
        Long resolved = ticket(null, "Resolved", support("first", 1));
        opened(resolved, old);
        Long notified = ticket(null, "Assigned", support("last", 3));
        opened(notified, old);
        moved(notified, 3, TicketEscalation.ENGINEERING, old);
        Long engineering = ticket(null, "Assigned", support("last", 3));
        opened(engineering, old);
        moved(engineering, 2, 3, old);

        autoEscalateService.autoEscalateTickets();
        Assertions.assertEquals(1, tier(due), "The setting is off");
        enableAutoEscalate(hours, now);
        autoEscalateService.autoEscalateTickets();
        Assertions.assertEquals(1, tier(due), "Time before the setting was enabled does not count");

        enableAutoEscalate(hours, old);
        autoEscalateService.autoEscalateTickets();
        Assertions.assertEquals(2, tier(due));
        Assertions.assertEquals(2, tier(withoutEvent));
        Assertions.assertEquals(1, tier(tooNew));
        Assertions.assertEquals(2, tier(justMoved));
        Assertions.assertEquals(1, tier(waiting));
        Assertions.assertEquals(1, tier(resolved));
        Assertions.assertEquals(1, mailbox.getMailsSentTo(ENGINEERING).size());
        Assertions.assertEquals(1,
                TicketEscalation.count("ticket.id = ?1 and automatic = true and actorId is null", due));

        autoEscalateService.autoEscalateTickets();
        Assertions.assertEquals(2, tier(due), "The time starts again at the new tier");
        Assertions.assertEquals(1, mailbox.getMailsSentTo(ENGINEERING).size());
    }

    private void seedReport() {
        LocalDateTime start = LocalDateTime.now().minusDays(10);
        Long one = ticket(null, "Assigned", support("first", 1));
        opened(one, start);
        moved(one, 1, 2, start.plusHours(2));
        moved(one, 2, 3, start.plusHours(5));
        moved(one, 3, TicketEscalation.ENGINEERING, start.plusHours(9));
        Long two = ticket(null, "Assigned", support("first", 1));
        message(two, "Opened before there were events", start);
        opened(two, start.plusHours(4));
        moved(two, 1, 2, start.plusHours(4));
        moved(two, 2, 1, start.plusHours(5));
        moved(two, 1, 2, start.plusHours(11));
        reportService.invalidateAll();
    }

    @Test
    @TestSecurity(user = "admin1", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin1") })
    void reportsEscalationsAndTheTimeAtEachTier() {
        ensureUser("admin1", "admin1@mnemosyne-systems.ai", User.TYPE_ADMIN);
        seedReport();

        ValidatableResponse report = RestAssured.given().queryParam("companyId", companyId).get("/api/reports").then()
                .statusCode(200).body("showEscalations", Matchers.equalTo(true));
        Assertions.assertEquals(List.of(Map.of("label", "Tier 1 to tier 2", "value", 3),
                Map.of("label", "Tier 2 to tier 3", "value", 1), Map.of("label", "Tier 3 to Engineering", "value", 1),
                Map.of("label", "Tier 2 to tier 1", "value", 1)), report.extract().path("escalations"));
        Assertions.assertEquals(
                List.of(Map.of("label", "Tier 1 to tier 2", "min", 2.0f, "avg", 4.0f, "max", 6.0f),
                        Map.of("label", "Tier 2 to tier 3", "min", 3.0f, "avg", 3.0f, "max", 3.0f),
                        Map.of("label", "Tier 3 to Engineering", "min", 4.0f, "avg", 4.0f, "max", 4.0f)),
                report.extract().path("escalationTime"));

        Long other = ensureCompany("Escalation other " + System.nanoTime());
        RestAssured.given().queryParam("companyId", other).get("/api/reports").then().statusCode(200)
                .body("escalations", Matchers.empty());
        RestAssured.given().get("/api/reports").then().statusCode(200).body("escalations",
                Matchers.not(Matchers.empty()));

        RestAssured.given().contentType(ContentType.URLENC).queryParam("companyId", companyId).post("/reports/export")
                .then().statusCode(200).contentType("application/pdf");
    }

    @Test
    @TestSecurity(user = "escalationsuper", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = "escalationsuper@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "escalationsuper") })
    void hidesEscalationsInTheReportForCustomers() {
        ensureUser("escalationsuper", "escalationsuper@mnemosyne-systems.ai", User.TYPE_SUPERUSER);
        ensureCompanyUsers(companyId, "escalationsuper@mnemosyne-systems.ai");
        seedReport();

        RestAssured.given().get("/api/reports").then().statusCode(200).body("showEscalations", Matchers.equalTo(false))
                .body("escalations", Matchers.empty()).body("escalationTime", Matchers.empty());
        RestAssured.given().contentType(ContentType.URLENC).post("/reports/superuser/export").then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "admin1", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin1") })
    void adminSetsTheTiersOfSupportUsers() {
        ensureUser("admin1", "admin1@mnemosyne-systems.ai", User.TYPE_ADMIN);
        Long id = support("tiers", 1);
        String email = email(id);

        saveTiers(id, email, User.TYPE_SUPPORT, 2, 3).statusCode(303);
        RestAssured.given().queryParam("userId", id).get("/api/admin/users/bootstrap").then().statusCode(200)
                .body("user.supportTiers", Matchers.equalTo(List.of(2, 3)));
        saveTiers(id, email, User.TYPE_SUPPORT, 4).statusCode(400);
        saveTiers(id, email, User.TYPE_USER, 2).statusCode(303);
        RestAssured.given().queryParam("userId", id).get("/api/admin/users/bootstrap").then().statusCode(200)
                .body("user.supportTiers", Matchers.empty());

        saveTiers(id, email, User.TYPE_SUPPORT, 1, 2).statusCode(303);
        RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC).post("/user/" + id + "/delete")
                .then().statusCode(303);
        Assertions.assertNull(User.findById(id));
    }

    private ValidatableResponse saveTiers(Long id, String email, String type, Object... tiers) {
        return RestAssured.given().redirects().follow(false).contentType(ContentType.URLENC)
                .formParam("name", email.substring(0, email.indexOf('@'))).formParam("email", email)
                .formParam("type", type).formParam("supportTiers", tiers).post("/user/" + id).then();
    }

    @Test
    @TestSecurity(user = "admin1", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin1") })
    void ownerSavesTheEscalationSettings() {
        ensureUser("admin1", "admin1@mnemosyne-systems.ai", User.TYPE_ADMIN);
        Map<String, Object> owner = RestAssured.given().get("/api/owner").then().statusCode(200)
                .body("autoEscalate", Matchers.equalTo(false)).body("autoEscalateHours", Matchers.equalTo(24)).extract()
                .as(Map.class);
        owner.put("supportIds", ids(owner.get("supportUsers")));
        owner.put("tamIds", ids(owner.get("tamUsers")));

        owner.put("engineeringEmail", " eng@mnemosyne-systems.ai ");
        owner.put("autoEscalate", true);
        owner.put("autoEscalateHours", 8);
        saveOwner(owner).statusCode(200).body("engineeringEmail", Matchers.equalTo("eng@mnemosyne-systems.ai"))
                .body("autoEscalate", Matchers.equalTo(true)).body("autoEscalateHours", Matchers.equalTo(8));
        LocalDateTime since = QuarkusTransaction.requiringNew().call(() -> installation().autoEscalateSince);
        Assertions.assertNotNull(since);

        owner.put("autoEscalateHours", 0);
        saveOwner(owner).statusCode(200).body("autoEscalateHours", Matchers.equalTo(1));
        Assertions.assertEquals(since, QuarkusTransaction.requiringNew().call(() -> installation().autoEscalateSince),
                "Saving again does not restart the time");

        owner.put("engineeringEmail", "not an email");
        saveOwner(owner).statusCode(400);
    }

    private ValidatableResponse saveOwner(Map<String, Object> owner) {
        return RestAssured.given().contentType(ContentType.JSON).body(owner).post("/api/owner").then();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> ids(Object users) {
        return ((List<Map<String, Object>>) users).stream().map(user -> user.get("id")).toList();
    }

    @Test
    @TestSecurity(user = "admin1", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin1") })
    void deletesATicketWithEscalations() {
        Long ticketId = ticket(null, "Assigned", support("first", 1));
        moved(ticketId, 1, 2, LocalDateTime.now());

        QuarkusTransaction.requiringNew().run(() -> Ticket.findById(ticketId).delete());

        Assertions.assertEquals(0, TicketEscalation.count("ticket.id", ticketId));
    }
}
