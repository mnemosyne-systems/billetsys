/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Entitlement;
import ai.mnemosyne_systems.model.Installation;
import ai.mnemosyne_systems.model.Level;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketStackTrace;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.model.event.Event;
import ai.mnemosyne_systems.model.event.EventConstants;
import ai.mnemosyne_systems.service.IncomingEmailService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TicketGroupingTest extends AccessTestSupport {

    @Inject
    IncomingEmailService incomingEmailService;

    private static String sampleStackTrace(String markerMethod) {
        return """
                java.lang.IllegalStateException: Failed in %s
                    at ai.mnemosyne.demo.%s.execute(%s.java:42)
                    at ai.mnemosyne.demo.EntryPoint.run(EntryPoint.java:18)
                """.formatted(markerMethod, markerMethod, markerMethod);
    }

    private Long ensureCompanyEntitlement(Long companyId, String entitlementName, String levelName, int levelMinutes) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Company company = Company.findById(companyId);
            Entitlement entitlement = Entitlement.find("name", entitlementName).firstResult();
            if (entitlement == null) {
                entitlement = new Entitlement();
                entitlement.name = entitlementName;
                entitlement.description = entitlementName + " entitlement";
                entitlement.persist();
            }
            Level level = Level.find("name", levelName).firstResult();
            if (level == null) {
                level = new Level();
                level.name = levelName;
                level.description = levelName + " level";
                level.level = levelMinutes;
                level.color = "White";
                level.persist();
            }
            CompanyEntitlement existing = CompanyEntitlement
                    .find("company = ?1 and entitlement = ?2 and supportLevel = ?3", company, entitlement, level)
                    .firstResult();
            if (existing != null) {
                return existing.id;
            }
            CompanyEntitlement entry = new CompanyEntitlement();
            entry.company = company;
            entry.entitlement = entitlement;
            entry.supportLevel = level;
            entry.date = LocalDate.now();
            entry.duration = CompanyEntitlement.DURATION_YEARLY;
            entry.persist();
            return entry.id;
        });
    }

    private Long ensureVersionForCompanyEntitlement(Long companyEntitlementId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            CompanyEntitlement ce = CompanyEntitlement.findById(companyEntitlementId);
            Version version = Version.find("entitlement = ?1 order by id asc", ce.entitlement).firstResult();
            if (version != null) {
                return version.id;
            }
            version = new Version();
            version.entitlement = ce.entitlement;
            version.name = "1.0.0";
            version.date = LocalDate.now();
            version.persist();
            return version.id;
        });
    }

    private void setGroupingEscalation(boolean enabled) {
        QuarkusTransaction.requiringNew().run(() -> {
            Installation installation = Installation.find("singletonKey", "installation").firstResult();
            if (installation == null) {
                Company ownerCompany = Company.find("order by id asc").firstResult();
                installation = new Installation();
                installation.singletonKey = "installation";
                installation.name = ownerCompany == null ? "billetsys" : ownerCompany.name;
                installation.company = ownerCompany;
                installation.ticketGroupingEscalate = enabled;
                installation.persist();
            } else {
                installation.ticketGroupingEscalate = enabled;
            }
        });
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void duplicateStackTraceInMessageAndAttachmentGroupsWithoutCreatingNewTicket() {
        setGroupingEscalation(false);
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Grouping Co " + System.nanoTime());
        Long normalEntId = ensureCompanyEntitlement(companyId, "Enterprise", "Normal", 1440);
        Long versionId = ensureVersionForCompanyEntitlement(normalEntId);
        String trace = sampleStackTrace("OrderHandler" + System.nanoTime());

        long beforeCount = QuarkusTransaction.requiringNew().call(() -> Ticket.count("company.id", companyId));
        Response first = RestAssured.given().redirects().follow(false).contentType("multipart/form-data")
                .multiPart("status", "Open").multiPart("title", "First crash report")
                .multiPart("companyId", companyId.toString()).multiPart("companyEntitlementId", normalEntId.toString())
                .multiPart("affectsVersionId", versionId.toString()).multiPart("message", "Crash in body:\n" + trace)
                .post("/support/tickets");
        first.then().statusCode(303);

        long afterFirstCount = QuarkusTransaction.requiringNew().call(() -> Ticket.count("company.id", companyId));
        Assertions.assertEquals(beforeCount + 1, afterFirstCount);
        Long originalId = QuarkusTransaction.requiringNew()
                .call(() -> Ticket.<Ticket> find("company.id = ?1 order by id desc", companyId).firstResult().id);

        Response second = RestAssured.given().redirects().follow(false).contentType("multipart/form-data")
                .multiPart("status", "Open").multiPart("title", "Duplicate crash from log file")
                .multiPart("companyId", companyId.toString()).multiPart("companyEntitlementId", normalEntId.toString())
                .multiPart("affectsVersionId", versionId.toString())
                .multiPart("message", "See attached stack trace log")
                .multiPart("attachments", "crash.log",
                        ("2026-12-10 10:11:12,000 ERROR [worker-2] " + trace).getBytes(StandardCharsets.UTF_8),
                        "text/plain")
                .post("/support/tickets");
        second.then().statusCode(303).header("Location",
                Matchers.endsWith("/support/tickets/" + originalId + "?grouped=1"));

        QuarkusTransaction.requiringNew().run(() -> {
            Assertions.assertEquals(afterFirstCount, Ticket.count("company.id", companyId));
            Ticket original = Ticket.findById(originalId);
            List<Message> messages = Message.find("ticket = ?1 order by id asc", original).list();
            Assertions.assertEquals(2, messages.size());
            Assertions.assertEquals("See attached stack trace log", messages.get(1).body);
            Assertions.assertEquals(1L, Attachment.count("message", messages.get(1)));
            TicketStackTrace registered = TicketStackTrace.find("ticket", original).firstResult();
            Assertions.assertNotNull(registered);
            Assertions.assertEquals(2, registered.occurrenceCount);
            Assertions.assertEquals(1L,
                    Event.count("key = ?1 and eventType = ?2", original.id, EventConstants.TICKET_GROUPED));
        });
    }

    @Test
    @TestSecurity(user = "admin1", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin1") })
    void ownerApiTogglesEscalationAndDuplicateStackTraceEscalatesExistingTicket() {
        ensureUser("admin1", "admin1@mnemosyne-systems.ai", User.TYPE_ADMIN);
        ensureUser("mailuser", "mailuser@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long ownerCompanyId = ensureCompany("mnemosyne systems");
        QuarkusTransaction.requiringNew().run(() -> {
            Company owner = Company.findById(ownerCompanyId);
            Installation installation = Installation.find("singletonKey", "installation").firstResult();
            if (installation == null) {
                installation = new Installation();
                installation.singletonKey = "installation";
                installation.name = owner.name;
                installation.company = owner;
                installation.persist();
            }
        });

        Map<String, Object> ownerBefore = RestAssured.given().get("/api/owner").then().statusCode(200).extract()
                .as(Map.class);
        ownerBefore.put("ticketGroupingEscalate", true);
        RestAssured.given().contentType(ContentType.JSON).body(ownerBefore).post("/api/owner").then().statusCode(200)
                .body("ticketGroupingEscalate", Matchers.equalTo(true));

        Long companyId = ensureCompany("Escalation Co " + System.nanoTime());
        ensureCompanyUsers(companyId, "mailuser@mnemosyne-systems.ai");
        Long normalEntId = ensureCompanyEntitlement(companyId, "Enterprise", "Normal", 1440);
        Long escalateEntId = ensureCompanyEntitlement(companyId, "Enterprise", "Escalate", 120);
        Long criticalEntId = ensureCompanyEntitlement(companyId, "Enterprise", "Critical", 60);

        String trace = sampleStackTrace("EscalateService" + System.nanoTime());
        Ticket initialTicket = QuarkusTransaction.requiringNew().call(() -> {
            Company company = Company.findById(companyId);
            User requester = User.find("email", "mailuser@mnemosyne-systems.ai").firstResult();
            CompanyEntitlement normal = CompanyEntitlement.findById(normalEntId);
            Ticket t = new Ticket();
            t.name = Ticket.nextName(company);
            t.title = "Normal ticket";
            t.status = "Open";
            t.company = company;
            t.requester = requester;
            t.companyEntitlement = normal;
            t.persist();
            return t;
        });

        IncomingEmailService.IncomingEmailResult firstEmail = incomingEmailService.processIncomingEmail(
                "mailuser@mnemosyne-systems.ai", "[" + initialTicket.name + "] Initial trace", trace, List.of());
        Assertions.assertTrue(firstEmail.processed());
        Assertions.assertEquals(initialTicket.name, firstEmail.ticketName());

        // Second email without [ticket.name] matches and escalates Normal -> Escalate
        IncomingEmailService.IncomingEmailResult secondEmail = incomingEmailService
                .processIncomingEmail("mailuser@mnemosyne-systems.ai", "Happened again", "Trace:\n" + trace, List.of());
        Assertions.assertTrue(secondEmail.processed());
        Assertions.assertEquals(initialTicket.name, secondEmail.ticketName());

        Long afterSecondEntId = QuarkusTransaction.requiringNew()
                .call(() -> Ticket.<Ticket> findById(initialTicket.id).companyEntitlement.id);
        Assertions.assertEquals(escalateEntId, afterSecondEntId);

        // Third email escalates Escalate -> Critical
        IncomingEmailService.IncomingEmailResult thirdEmail = incomingEmailService.processIncomingEmail(
                "mailuser@mnemosyne-systems.ai", "Happened a third time", "Trace:\n" + trace, List.of());
        Assertions.assertTrue(thirdEmail.processed());
        Assertions.assertEquals(initialTicket.name, thirdEmail.ticketName());

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket afterThird = Ticket.findById(initialTicket.id);
            Assertions.assertEquals(criticalEntId, afterThird.companyEntitlement.id);
            Assertions.assertEquals(2L,
                    Event.count("key = ?1 and eventType = ?2", initialTicket.id, EventConstants.TICKET_ESCALATED));
        });

        setGroupingEscalation(false);
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support1") })
    void doesNotGroupAcrossCompaniesOrIntoClosedTicketsAndDeletesCleanly() {
        setGroupingEscalation(false);
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        ensureDefaultCategories();
        Long companyA = ensureCompany("Isolate Co A " + System.nanoTime());
        Long companyB = ensureCompany("Isolate Co B " + System.nanoTime());
        Long entA = ensureCompanyEntitlement(companyA, "Enterprise", "Normal", 1440);
        Long entB = ensureCompanyEntitlement(companyB, "Enterprise", "Normal", 1440);
        Long versionId = ensureVersionForCompanyEntitlement(entA);
        String trace = sampleStackTrace("CrossTenant" + System.nanoTime());

        RestAssured.given().redirects().follow(false).contentType("multipart/form-data").multiPart("status", "Open")
                .multiPart("title", "Company A trace").multiPart("companyId", companyA.toString())
                .multiPart("companyEntitlementId", entA.toString()).multiPart("affectsVersionId", versionId.toString())
                .multiPart("message", trace).post("/support/tickets").then().statusCode(303);

        // Same stack trace in Company B must create a separate ticket
        RestAssured.given().redirects().follow(false).contentType("multipart/form-data").multiPart("status", "Open")
                .multiPart("title", "Company B trace").multiPart("companyId", companyB.toString())
                .multiPart("companyEntitlementId", entB.toString()).multiPart("affectsVersionId", versionId.toString())
                .multiPart("message", trace).post("/support/tickets").then().statusCode(303)
                .header("Location", Matchers.not(Matchers.containsString("grouped=1")));

        QuarkusTransaction.requiringNew().run(() -> {
            Assertions.assertEquals(1L, Ticket.count("company.id", companyA));
            Assertions.assertEquals(1L, Ticket.count("company.id", companyB));
        });

        // Close Company A's ticket; a new submission should open a fresh ticket
        Long ticketAId = QuarkusTransaction.requiringNew().call(() -> {
            Ticket managed = Ticket.find("company.id", companyA).firstResult();
            managed.status = "Closed";
            return managed.id;
        });
        RestAssured.given().redirects().follow(false).contentType("multipart/form-data").multiPart("status", "Open")
                .multiPart("title", "Company A new after close").multiPart("companyId", companyA.toString())
                .multiPart("companyEntitlementId", entA.toString()).multiPart("affectsVersionId", versionId.toString())
                .multiPart("message", trace).post("/support/tickets").then().statusCode(303)
                .header("Location", Matchers.not(Matchers.containsString("grouped=1")));
        Assertions.assertEquals(2L, QuarkusTransaction.requiringNew().call(() -> Ticket.count("company.id", companyA)));

        // Deleting a ticket with stack trace rows succeeds cleanly
        RestAssured.given().redirects().follow(false).post("/tickets/" + ticketAId + "/delete").then().statusCode(303);
        Assertions.assertNull(QuarkusTransaction.requiringNew().call(() -> Ticket.findById(ticketAId)));
    }

    @Test
    @TestSecurity(user = "groupuser", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = "groupuser@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "groupuser") })
    void userTicketCreationGroupsMatchingAttachmentAndReopensResolvedTicket() {
        setGroupingEscalation(false);
        ensureUser("groupuser", "groupuser@mnemosyne-systems.ai", User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("User Grouping Co " + System.nanoTime());
        ensureCompanyUsers(companyId, "groupuser@mnemosyne-systems.ai");
        Long entId = ensureCompanyEntitlement(companyId, "Enterprise", "Normal", 1440);
        Long versionId = ensureVersionForCompanyEntitlement(entId);
        String trace = sampleStackTrace("UserAttachment" + System.nanoTime());

        RestAssured.given().redirects().follow(false).contentType("multipart/form-data").multiPart("status", "Open")
                .multiPart("title", "User crash report").multiPart("companyEntitlementId", entId.toString())
                .multiPart("affectsVersionId", versionId.toString()).multiPart("message", "Attached crash")
                .multiPart("attachments", "trace.txt", trace.getBytes(StandardCharsets.UTF_8), "text/plain")
                .post("/user/tickets").then().statusCode(303);

        Long ticketId = QuarkusTransaction.requiringNew().call(() -> {
            Ticket t = Ticket.find("company.id = ?1 order by id desc", companyId).firstResult();
            t.status = "Resolved";
            return t.id;
        });

        RestAssured.given().redirects().follow(false).contentType("multipart/form-data").multiPart("status", "Open")
                .multiPart("title", "Same crash again").multiPart("companyEntitlementId", entId.toString())
                .multiPart("affectsVersionId", versionId.toString()).multiPart("message", trace).post("/user/tickets")
                .then().statusCode(303)
                .header("Location", Matchers.endsWith("/user/tickets/" + ticketId + "?grouped=1"));

        QuarkusTransaction.requiringNew().run(() -> {
            Assertions.assertEquals(1L, Ticket.count("company.id", companyId));
            Ticket t = Ticket.findById(ticketId);
            Assertions.assertEquals("Open", t.status);
            Assertions.assertEquals(2L, Message.count("ticket", t));
        });
    }

    @Test
    void incomingEmailDoesNotGroupRegularUserOntoAnotherRequestersTicket() {
        setGroupingEscalation(false);
        String suffix = String.valueOf(System.nanoTime());
        String userOneEmail = "mail-one-" + suffix + "@mnemosyne-systems.ai";
        String userTwoEmail = "mail-two-" + suffix + "@mnemosyne-systems.ai";
        ensureUser("mail-one-" + suffix, userOneEmail, User.TYPE_USER);
        ensureUser("mail-two-" + suffix, userTwoEmail, User.TYPE_USER);
        ensureDefaultCategories();
        Long companyId = ensureCompany("Mail Requester Isolation Co " + suffix);
        ensureCompanyUsers(companyId, userOneEmail, userTwoEmail);
        ensureCompanyEntitlement(companyId, "Enterprise", "Normal", 1440);
        String trace = sampleStackTrace("RequesterIso" + suffix);

        IncomingEmailService.IncomingEmailResult first = incomingEmailService.processIncomingEmail(userOneEmail,
                "First requester crash", "Trace:\n" + trace, List.of());
        IncomingEmailService.IncomingEmailResult second = incomingEmailService.processIncomingEmail(userTwoEmail,
                "Second requester crash", "Trace:\n" + trace, List.of());

        Assertions.assertTrue(first.processed());
        Assertions.assertTrue(second.processed());
        Assertions.assertNotEquals(first.ticketName(), second.ticketName());
        Assertions.assertEquals(2L,
                QuarkusTransaction.requiringNew().call(() -> Ticket.count("company.id", companyId)));
    }
}
