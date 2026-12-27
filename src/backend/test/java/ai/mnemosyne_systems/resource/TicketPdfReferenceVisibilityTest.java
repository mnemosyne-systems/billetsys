/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Article;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CrossReference;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.service.CrossReferenceService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

@QuarkusTest
class TicketPdfReferenceVisibilityTest extends AccessTestSupport {

    private static final String USER_A_EMAIL = "pdfref-user-a@mnemosyne-systems.ai";
    private static final String USER_A_OTHER_EMAIL = "pdfref-user-a2@mnemosyne-systems.ai";
    private static final String USER_B_EMAIL = "pdfref-user-b@mnemosyne-systems.ai";
    private static final String SUPERUSER_A_EMAIL = "pdfref-super-a@mnemosyne-systems.ai";
    private static final String SUPPORT_EMAIL = "pdfref-support@mnemosyne-systems.ai";

    private record SeededTickets(Long ticketAId, String accessibleName, String accessibleTitle,
            String sameCoOtherRequesterName, String sameCoOtherRequesterTitle, String otherCompanyName,
            String otherCompanyTitle, String publicArticleTitle, String privateArticleTitle) {
    }

    @Test
    @TestSecurity(user = "pdfref-user-a", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = USER_A_EMAIL), @Claim(key = "sub", value = "pdfref-user-a") })
    void userPdfExportHidesUnauthorizedAndPrivateMessageReferences() throws Exception {
        SeededTickets seeded = seedCrossReferences();

        String text = exportText(seeded.ticketAId());
        Assertions.assertTrue(text.contains(seeded.accessibleName()));
        Assertions.assertTrue(text.contains(seeded.accessibleTitle()));
        Assertions.assertTrue(text.contains(seeded.publicArticleTitle()));

        Assertions.assertFalse(text.contains(seeded.otherCompanyName()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.otherCompanyTitle()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.sameCoOtherRequesterName()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.sameCoOtherRequesterTitle()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.privateArticleTitle()), () -> "Unexpected PDF:\n" + text);
    }

    @Test
    @TestSecurity(user = "pdfref-super-a", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPERUSER_A_EMAIL),
            @Claim(key = "sub", value = "pdfref-super-a") })
    void superuserPdfExportHidesOtherCompanyAndPrivateMessageReferences() throws Exception {
        SeededTickets seeded = seedCrossReferences();

        String text = exportText(seeded.ticketAId());
        Assertions.assertTrue(text.contains(seeded.accessibleName()));
        Assertions.assertTrue(text.contains(seeded.publicArticleTitle()));

        Assertions.assertFalse(text.contains(seeded.otherCompanyName()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.otherCompanyTitle()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.sameCoOtherRequesterName()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.sameCoOtherRequesterTitle()), () -> "Unexpected PDF:\n" + text);
        Assertions.assertFalse(text.contains(seeded.privateArticleTitle()), () -> "Unexpected PDF:\n" + text);
    }

    @Test
    @TestSecurity(user = "pdfref-support", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPPORT_EMAIL),
            @Claim(key = "sub", value = "pdfref-support") })
    void supportPdfExportIncludesAllCrossReferences() throws Exception {
        SeededTickets seeded = seedCrossReferences();

        String text = exportText(seeded.ticketAId());
        Assertions.assertTrue(text.contains(seeded.accessibleName()));
        Assertions.assertTrue(text.contains(seeded.otherCompanyName()));
        Assertions.assertTrue(text.contains(seeded.otherCompanyTitle()));
        Assertions.assertTrue(text.contains(seeded.sameCoOtherRequesterName()));
        Assertions.assertTrue(text.contains(seeded.privateArticleTitle()));
    }

    @Transactional
    SeededTickets seedCrossReferences() {
        ensureUser("pdfref-user-a", USER_A_EMAIL, User.TYPE_USER);
        ensureUser("pdfref-user-a2", USER_A_OTHER_EMAIL, User.TYPE_USER);
        ensureUser("pdfref-user-b", USER_B_EMAIL, User.TYPE_USER);
        ensureUser("pdfref-super-a", SUPERUSER_A_EMAIL, User.TYPE_SUPERUSER);
        ensureUser("pdfref-support", SUPPORT_EMAIL, User.TYPE_SUPPORT);
        ensureDefaultCategories();

        Long companyAId = ensureCompany("Alpha Pdf Co");
        ensureCompanyUsers(companyAId, USER_A_EMAIL, USER_A_OTHER_EMAIL, SUPERUSER_A_EMAIL);
        Long companyBId = ensureCompany("Beta Pdf Co");
        ensureCompanyUsers(companyBId, USER_B_EMAIL);

        User userA = User.find("email", USER_A_EMAIL).firstResult();
        User userOtherA = User.find("email", USER_A_OTHER_EMAIL).firstResult();
        User userB = User.find("email", USER_B_EMAIL).firstResult();
        User support = User.find("email", SUPPORT_EMAIL).firstResult();

        Ticket ticketA = createTicket(companyAId, userA, "PDFREF_MAIN_TICKET");
        Ticket accessible = createTicket(companyAId, userA, "PDFREF_ACCESSIBLE_TITLE");
        Ticket sameCoOther = createTicket(companyAId, userOtherA, "PDFREF_OTHER_REQUESTER_TITLE");
        Ticket otherCo = createTicket(companyBId, userB, "CONFIDENTIAL_COMPANY_B_TITLE");

        Article publicArticle = createArticle("PDFREF_PUBLIC_ARTICLE_TITLE");
        Article privateArticle = createArticle("INTERNAL_SUPPORT_ARTICLE_TITLE");

        Message publicMsg = addMessage(ticketA, support, true,
                "Public note #[" + accessible.id + "] and #[" + otherCo.id + "] and $[" + publicArticle.id + "]");
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, accessible.id);
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, otherCo.id);
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_ARTICLE, publicArticle.id);

        Message privateMsg = addMessage(ticketA, support, false,
                "Internal note #[" + sameCoOther.id + "] and #[" + otherCo.id + "] and $[" + privateArticle.id + "]");
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, sameCoOther.id);
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, otherCo.id);
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_ARTICLE, privateArticle.id);

        Message backwardMsg = addMessage(otherCo, support, true, "Backward ref #[" + ticketA.id + "]");
        addReference(backwardMsg, otherCo, CrossReferenceService.TARGET_TYPE_TICKET, ticketA.id);

        return new SeededTickets(ticketA.id, accessible.name, accessible.title, sameCoOther.name, sameCoOther.title,
                otherCo.name, otherCo.title, publicArticle.title, privateArticle.title);
    }

    private Ticket createTicket(Long companyId, User requester, String title) {
        Company company = Company.findById(companyId);
        Ticket ticket = new Ticket();
        ticket.name = Ticket.nextName(company);
        ticket.title = title;
        ticket.status = "Open";
        ticket.company = company;
        ticket.requester = requester;
        ticket.persist();
        return ticket;
    }

    private Article createArticle(String title) {
        Article article = Article.find("title", title).firstResult();
        if (article != null) {
            return article;
        }
        article = new Article();
        article.title = title;
        article.body = "Body for " + title;
        article.persist();
        return article;
    }

    private Message addMessage(Ticket ticket, User author, boolean isPublic, String body) {
        Message message = new Message();
        message.ticket = ticket;
        message.author = author;
        message.isPublic = isPublic;
        message.body = body;
        message.date = LocalDateTime.now();
        message.persist();
        return message;
    }

    private void addReference(Message sourceMessage, Ticket sourceTicket, String targetType, Long targetId) {
        CrossReference ref = new CrossReference();
        ref.sourceMessage = sourceMessage;
        ref.sourceTicket = sourceTicket;
        ref.targetType = targetType;
        ref.targetId = targetId;
        ref.createdAt = LocalDateTime.now();
        ref.persist();
    }

    private String exportText(Long ticketId) throws Exception {
        byte[] pdf = RestAssured.given().get("/tickets/export/" + ticketId).then().statusCode(200)
                .contentType("application/pdf").extract().asByteArray();
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder out = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                out.append(extractor.getTextFromPage(page)).append('\n');
            }
            return out.toString();
        }
    }
}
