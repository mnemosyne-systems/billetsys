/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.util.AttachmentHelper;
import io.quarkus.mailer.Mail;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestProfile(IncomingEmailResourceTest.IncomingMailEnabledProfile.class)
class IncomingEmailResourceTest extends AccessTestSupport {

    private static final String TOKEN = "incoming-mail-test-token";

    private RequestSpecification incoming() {
        return RestAssured.given().contentType("multipart/form-data").header("Authorization", "Bearer " + TOKEN);
    }

    @Test
    void incomingEmailRequiresToken() {
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Incoming Token Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai");
        String missingBody = "No token " + System.nanoTime();
        String wrongBody = "Wrong token " + System.nanoTime();

        RestAssured.given().contentType("multipart/form-data").multiPart("from", "user@mnemosyne-systems.ai")
                .multiPart("subject", "No token").multiPart("body", missingBody).post("/mail/incoming").then()
                .statusCode(401).header("WWW-Authenticate", "Bearer");
        Assertions.assertNull(findMessageByBody(missingBody));

        RestAssured.given().contentType("multipart/form-data").header("Authorization", "Bearer " + TOKEN + "x")
                .multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Wrong token")
                .multiPart("body", wrongBody).post("/mail/incoming").then().statusCode(401);
        Assertions.assertNull(findMessageByBody(wrongBody));
    }

    @Test
    void incomingEmailAnswersKnownAndUnknownSendersAlike() {
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Incoming Same Answer Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai");
        String knownBody = "Known sender " + System.nanoTime();
        String unknownBody = "Unknown sender " + System.nanoTime();

        Response known = incoming().multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Help")
                .multiPart("body", knownBody).post("/mail/incoming");
        Response unknown = incoming().multiPart("from", "missing@mnemosyne-systems.ai").multiPart("subject", "Help")
                .multiPart("body", unknownBody).post("/mail/incoming");

        Assertions.assertEquals(202, known.statusCode());
        Assertions.assertEquals(known.statusCode(), unknown.statusCode());
        Assertions.assertEquals(known.asString(), unknown.asString());
        Assertions.assertNotNull(findMessageByBody(knownBody));
        Assertions.assertNull(findMessageByBody(unknownBody));
    }

    @Test
    void incomingEmailWithTicketSubjectAddsMessageAndAttachments() {
        mailbox.clear();
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("tam1", "tam1@mnemosyne-systems.ai", User.TYPE_TAM);
        Long companyId = ensureCompany("Incoming Existing Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai", "tam1@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyId);
        String body = "Incoming body " + System.nanoTime();

        incoming().multiPart("from", "user@mnemosyne-systems.ai")
                .multiPart("subject", "[" + ticket.name + "] Re: update").multiPart("body", body)
                .multiPart("attachments", "incoming.txt", "incoming".getBytes(StandardCharsets.UTF_8), "text/plain")
                .multiPart("attachments", "page.html", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8),
                        "text/html")
                .post("/mail/incoming").then().statusCode(202);

        Message saved = findMessageByBody(body);
        Assertions.assertNotNull(saved);
        Assertions.assertEquals(ticket.id, saved.ticket.id);
        List<Attachment> attachments = Attachment.find("message = ?1", saved).list();
        Assertions.assertEquals(2, attachments.size());
        for (Attachment attachment : attachments) {
            String inline = AttachmentHelper.inlineType(attachment.name, attachment.mimeType, attachment.data);
            if ("incoming.txt".equals(attachment.name)) {
                Assertions.assertEquals("text/plain; charset=UTF-8", inline);
            } else {
                Assertions.assertNull(inline);
            }
        }

        List<Mail> userMessages = mailbox.getMailsSentTo("user@mnemosyne-systems.ai");
        Assertions.assertFalse(userMessages.isEmpty());
        Assertions.assertTrue(userMessages.get(userMessages.size() - 1).getSubject().contains("[" + ticket.name + "]"));
    }

    @Test
    void incomingEmailWithoutTicketSubjectCreatesTicket() {
        mailbox.clear();
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyId = ensureCompany("Incoming New Co");
        ensureCompanyUsers(companyId, "user@mnemosyne-systems.ai");
        ensureTicket(companyId);
        String body = "Create ticket from incoming mail " + System.nanoTime();

        incoming().multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Need support now")
                .multiPart("body", body).post("/mail/incoming").then().statusCode(202);

        Message saved = findMessageByBody(body);
        Assertions.assertNotNull(saved);
        Assertions.assertNotNull(saved.ticket);
        Assertions.assertNotNull(saved.ticket.name);
        Assertions.assertTrue(saved.ticket.name.contains("-"));
    }

    @Test
    void incomingEmailIgnoresUnknownOrMismatchedFrom() {
        mailbox.clear();
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("other", "other@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("orphan", "orphan@mnemosyne-systems.ai", User.TYPE_USER);
        Long companyA = ensureCompany("Incoming Match Co");
        Long companyB = ensureCompany("Incoming Other Co");
        ensureCompanyUsers(companyA, "user@mnemosyne-systems.ai");
        ensureCompanyUsers(companyB, "other@mnemosyne-systems.ai");
        Ticket ticket = ensureTicket(companyA);
        String unknownBody = "Unknown user incoming " + System.nanoTime();
        String mismatchBody = "Mismatched user incoming " + System.nanoTime();
        String orphanBody = "Orphan user incoming " + System.nanoTime();

        incoming().multiPart("from", "missing@mnemosyne-systems.ai")
                .multiPart("subject", "[" + ticket.name + "] Not allowed").multiPart("body", unknownBody)
                .post("/mail/incoming").then().statusCode(202);
        Assertions.assertNull(findMessageByBody(unknownBody));

        incoming().multiPart("from", "other@mnemosyne-systems.ai")
                .multiPart("subject", "[" + ticket.name + "] Not allowed").multiPart("body", mismatchBody)
                .post("/mail/incoming").then().statusCode(202);
        Assertions.assertNull(findMessageByBody(mismatchBody));

        incoming().multiPart("from", "orphan@mnemosyne-systems.ai").multiPart("subject", "Create ticket")
                .multiPart("body", orphanBody).post("/mail/incoming").then().statusCode(202);
        Assertions.assertNull(findMessageByBody(orphanBody));
    }

    @Test
    void incomingEmailRequiresBody() {
        incoming().multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Missing body")
                .post("/mail/incoming").then().statusCode(400);

        incoming().multiPart("from", "user@mnemosyne-systems.ai").multiPart("subject", "Blank body")
                .multiPart("body", "   ").post("/mail/incoming").then().statusCode(400);
    }

    @Test
    void incomingEmailNormalizesSenderAndAssignsCompanyTamsOnNewTicket() {
        mailbox.clear();
        ensureUser("normalize-user", "normalize-user@mnemosyne-systems.ai", User.TYPE_USER);
        ensureUser("normalize-tam", "normalize-tam@mnemosyne-systems.ai", User.TYPE_TAM);
        Long companyId = ensureCompany("Incoming Normalize Co");
        ensureCompanyUsers(companyId, "normalize-user@mnemosyne-systems.ai", "normalize-tam@mnemosyne-systems.ai");
        ensureTicket(companyId);
        String body = "Normalized incoming " + System.nanoTime();

        incoming().multiPart("from", " NORMALIZE-USER@MNEMOSYNE-SYSTEMS.AI ")
                .multiPart("subject", "Create normalized ticket").multiPart("body", body).post("/mail/incoming").then()
                .statusCode(202);

        Message saved = findMessageByBody(body);
        Assertions.assertNotNull(saved);
        Assertions.assertNotNull(saved.ticket);
        User tamUser = User.find("email", "normalize-tam@mnemosyne-systems.ai").firstResult();
        Assertions.assertNotNull(tamUser);
        Assertions.assertTrue(ticketHasTamUser(saved.ticket.id, tamUser.id));
    }

    public static class IncomingMailEnabledProfile implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("ticket.mail.incoming.enabled", "true", "ticket.mail.incoming.token", TOKEN);
        }
    }
}
