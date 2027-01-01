/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Article;
import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.CrossReference;
import ai.mnemosyne_systems.model.Entitlement;
import ai.mnemosyne_systems.model.Level;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketStackTrace;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.service.CrossReferenceService;
import ai.mnemosyne_systems.service.TicketGroupingService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import jakarta.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TicketApiReferenceVisibilityTest extends AccessTestSupport {

    private static final String USER_A_EMAIL = "apiref-user-a@mnemosyne-systems.ai";
    private static final String USER_A_OTHER_EMAIL = "apiref-user-a2@mnemosyne-systems.ai";
    private static final String USER_B_EMAIL = "apiref-user-b@mnemosyne-systems.ai";
    private static final String SUPERUSER_A_EMAIL = "apiref-super-a@mnemosyne-systems.ai";
    private static final String SUPPORT_EMAIL = "apiref-support@mnemosyne-systems.ai";

    private static final List<String> TEST_TICKET_TITLES = List.of("APIREF_MAIN_TICKET", "APIREF_ACCESSIBLE_TITLE",
            "APIREF_OTHER_REQUESTER_TITLE", "APIREF_PRIVATE_ACCESSIBLE_TITLE", "APIREF_CONFIDENTIAL_COMPANY_B_TITLE",
            "APIREF_SUPERUSER_CREATED_TITLE", "APIREF_SUPERUSER_GROUPED_TITLE", "APIREF_SUPPORT_CREATED_TITLE",
            "APIREF_USER_CREATED_TITLE");
    private static final List<String> TEST_ARTICLE_TITLES = List.of("APIREF_PUBLIC_ARTICLE_TITLE",
            "APIREF_INTERNAL_SUPPORT_ARTICLE_TITLE");

    @AfterEach
    void cleanup() {
        QuarkusTransaction.requiringNew().run(() -> {
            List<Ticket> tickets = Ticket.list("title in ?1", TEST_TICKET_TITLES);
            if (!tickets.isEmpty()) {
                List<Long> ticketIds = tickets.stream().map(t -> t.id).toList();
                CrossReference.delete("sourceTicket in ?1 or (targetType = ?2 and targetId in ?3)", tickets,
                        CrossReferenceService.TARGET_TYPE_TICKET, ticketIds);
                TicketStackTrace.delete("ticket in ?1", tickets);
                Message.delete("ticket in ?1", tickets);
                Ticket.delete("id in ?1", ticketIds);
            }
            Article.delete("title in ?1", TEST_ARTICLE_TITLES);
        });
    }

    private record SeededTickets(Long ticketAId, Long accessibleId, String accessibleName, Long sameCoOtherId,
            String sameCoOtherName, Long privateOnlyAccessibleId, String privateOnlyAccessibleName, Long otherCompanyId,
            String otherCompanyName, Long publicArticleId, String publicArticleTitle, Long privateArticleId,
            String privateArticleTitle) {
    }

    @Test
    @TestSecurity(user = "apiref-user-a", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = USER_A_EMAIL), @Claim(key = "sub", value = "apiref-user-a") })
    void userApiHidesPrivateReferencesAndUnauthorizedTicketLinks() {
        SeededTickets seeded = seedCrossReferences();

        io.restassured.response.Response refs = RestAssured.given()
                .get("/api/user/tickets/" + seeded.ticketAId() + "/references").then().statusCode(200).extract()
                .response();
        List<Long> forwardIds = refs.jsonPath().getList("references.ticketId", Long.class);
        List<Long> backwardIds = refs.jsonPath().getList("referencedBy.ticketId", Long.class);
        List<Long> articleIds = refs.jsonPath().getList("articles.articleId", Long.class);

        Assertions.assertTrue(forwardIds.contains(seeded.accessibleId()));
        Assertions.assertFalse(forwardIds.contains(seeded.sameCoOtherId()));
        Assertions.assertFalse(forwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertFalse(forwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(backwardIds.contains(seeded.accessibleId()));
        Assertions.assertFalse(backwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertFalse(backwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(articleIds.contains(seeded.publicArticleId()));
        Assertions.assertFalse(articleIds.contains(seeded.privateArticleId()));

        List<String> bodies = RestAssured.given().get("/api/user/tickets/" + seeded.ticketAId()).then().statusCode(200)
                .extract().path("messages.body");
        String joined = String.join("\n", bodies);
        Assertions.assertTrue(
                joined.contains("[#" + seeded.accessibleName() + "](/user/tickets/" + seeded.accessibleId() + ")"));
        Assertions.assertFalse(joined.contains(seeded.otherCompanyName()), joined);
        Assertions.assertFalse(joined.contains(seeded.sameCoOtherName()), joined);
        Assertions.assertTrue(joined.contains("#[" + seeded.otherCompanyId() + "]"), joined);
    }

    @Test
    @TestSecurity(user = "apiref-super-a", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPERUSER_A_EMAIL),
            @Claim(key = "sub", value = "apiref-super-a") })
    void superuserApiRejectsOtherCompanyReferencesAndHidesPrivateOrCrossCompanyRefs() {
        SeededTickets seeded = seedCrossReferences();

        RestAssured.given().get("/api/superuser/tickets/" + seeded.otherCompanyId() + "/references").then()
                .statusCode(404);

        io.restassured.response.Response refs = RestAssured.given()
                .get("/api/superuser/tickets/" + seeded.ticketAId() + "/references").then().statusCode(200).extract()
                .response();
        List<Long> forwardIds = refs.jsonPath().getList("references.ticketId", Long.class);
        List<Long> backwardIds = refs.jsonPath().getList("referencedBy.ticketId", Long.class);
        List<Long> articleIds = refs.jsonPath().getList("articles.articleId", Long.class);

        Assertions.assertTrue(forwardIds.contains(seeded.accessibleId()));
        Assertions.assertTrue(forwardIds.contains(seeded.sameCoOtherId()));
        Assertions.assertFalse(forwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertFalse(forwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(backwardIds.contains(seeded.accessibleId()));
        Assertions.assertFalse(backwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertFalse(backwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(articleIds.contains(seeded.publicArticleId()));
        Assertions.assertFalse(articleIds.contains(seeded.privateArticleId()));

        List<String> bodies = RestAssured.given().get("/api/superuser/tickets/" + seeded.ticketAId()).then()
                .statusCode(200).extract().path("messages.body");
        String joined = String.join("\n", bodies);
        Assertions.assertTrue(joined
                .contains("[#" + seeded.accessibleName() + "](/superuser/tickets/" + seeded.accessibleId() + ")"));
        Assertions.assertFalse(joined.contains(seeded.otherCompanyName()), joined);
        Assertions.assertTrue(joined.contains("#[" + seeded.otherCompanyId() + "]"), joined);
    }

    @Test
    @TestSecurity(user = "apiref-support", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPPORT_EMAIL),
            @Claim(key = "sub", value = "apiref-support") })
    void supportApiIncludesAllSupportVisibleReferencesAndLinks() {
        SeededTickets seeded = seedCrossReferences();

        io.restassured.response.Response refs = RestAssured.given()
                .get("/api/support/tickets/" + seeded.ticketAId() + "/references").then().statusCode(200).extract()
                .response();
        List<Long> forwardIds = refs.jsonPath().getList("references.ticketId", Long.class);
        List<Long> backwardIds = refs.jsonPath().getList("referencedBy.ticketId", Long.class);
        List<Long> articleIds = refs.jsonPath().getList("articles.articleId", Long.class);

        Assertions.assertTrue(forwardIds.contains(seeded.accessibleId()));
        Assertions.assertTrue(forwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertTrue(forwardIds.contains(seeded.sameCoOtherId()));
        Assertions.assertTrue(forwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(backwardIds.contains(seeded.accessibleId()));
        Assertions.assertTrue(backwardIds.contains(seeded.otherCompanyId()));
        Assertions.assertTrue(backwardIds.contains(seeded.privateOnlyAccessibleId()));

        Assertions.assertTrue(articleIds.contains(seeded.publicArticleId()));
        Assertions.assertTrue(articleIds.contains(seeded.privateArticleId()));

        List<String> bodies = RestAssured.given().get("/api/support/tickets/" + seeded.ticketAId()).then()
                .statusCode(200).extract().path("messages.body");
        String joined = String.join("\n", bodies);
        Assertions.assertTrue(joined
                .contains("[#" + seeded.otherCompanyName() + "](/support/tickets/" + seeded.otherCompanyId() + ")"));
    }

    @Transactional
    SeededTickets seedCrossReferences() {
        Ticket existing = Ticket.find("title", "APIREF_MAIN_TICKET").firstResult();
        if (existing != null) {
            Ticket accessible = Ticket.find("title", "APIREF_ACCESSIBLE_TITLE").firstResult();
            Ticket sameCoOther = Ticket.find("title", "APIREF_OTHER_REQUESTER_TITLE").firstResult();
            Ticket privateOnly = Ticket.find("title", "APIREF_PRIVATE_ACCESSIBLE_TITLE").firstResult();
            Ticket otherCo = Ticket.find("title", "APIREF_CONFIDENTIAL_COMPANY_B_TITLE").firstResult();
            Article publicArticle = Article.find("title", "APIREF_PUBLIC_ARTICLE_TITLE").firstResult();
            Article privateArticle = Article.find("title", "APIREF_INTERNAL_SUPPORT_ARTICLE_TITLE").firstResult();
            return new SeededTickets(existing.id, accessible.id, accessible.name, sameCoOther.id, sameCoOther.name,
                    privateOnly.id, privateOnly.name, otherCo.id, otherCo.name, publicArticle.id, publicArticle.title,
                    privateArticle.id, privateArticle.title);
        }

        ensureUser("apiref-user-a", USER_A_EMAIL, User.TYPE_USER);
        ensureUser("apiref-user-a2", USER_A_OTHER_EMAIL, User.TYPE_USER);
        ensureUser("apiref-user-b", USER_B_EMAIL, User.TYPE_USER);
        ensureUser("apiref-super-a", SUPERUSER_A_EMAIL, User.TYPE_SUPERUSER);
        ensureUser("apiref-support", SUPPORT_EMAIL, User.TYPE_SUPPORT);
        ensureDefaultCategories();

        Long companyAId = ensureCompany("Alpha ApiRef Co");
        ensureCompanyUsers(companyAId, USER_A_EMAIL, USER_A_OTHER_EMAIL, SUPERUSER_A_EMAIL);
        Long companyBId = ensureCompany("Beta ApiRef Co");
        ensureCompanyUsers(companyBId, USER_B_EMAIL);

        User userA = User.find("email", USER_A_EMAIL).firstResult();
        User userOtherA = User.find("email", USER_A_OTHER_EMAIL).firstResult();
        User userB = User.find("email", USER_B_EMAIL).firstResult();
        User support = User.find("email", SUPPORT_EMAIL).firstResult();

        Ticket ticketA = createTicket(companyAId, userA, "APIREF_MAIN_TICKET");
        Ticket accessible = createTicket(companyAId, userA, "APIREF_ACCESSIBLE_TITLE");
        Ticket sameCoOther = createTicket(companyAId, userOtherA, "APIREF_OTHER_REQUESTER_TITLE");
        Ticket privateOnly = createTicket(companyAId, userA, "APIREF_PRIVATE_ACCESSIBLE_TITLE");
        Ticket otherCo = createTicket(companyBId, userB, "APIREF_CONFIDENTIAL_COMPANY_B_TITLE");

        Article publicArticle = createArticle("APIREF_PUBLIC_ARTICLE_TITLE");
        Article privateArticle = createArticle("APIREF_INTERNAL_SUPPORT_ARTICLE_TITLE");

        Message publicMsg = addMessage(ticketA, support, true, "Public note #[" + accessible.id + "] #["
                + sameCoOther.id + "] #[" + otherCo.id + "] $[" + publicArticle.id + "]");
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, accessible.id);
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, sameCoOther.id);
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, otherCo.id);
        addReference(publicMsg, ticketA, CrossReferenceService.TARGET_TYPE_ARTICLE, publicArticle.id);

        Message privateMsg = addMessage(ticketA, support, false,
                "Internal note #[" + privateOnly.id + "] #[" + otherCo.id + "] $[" + privateArticle.id + "]");
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, privateOnly.id);
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_TICKET, otherCo.id);
        addReference(privateMsg, ticketA, CrossReferenceService.TARGET_TYPE_ARTICLE, privateArticle.id);

        Message publicBackwardMsg = addMessage(accessible, support, true, "Public backward #[" + ticketA.id + "]");
        addReference(publicBackwardMsg, accessible, CrossReferenceService.TARGET_TYPE_TICKET, ticketA.id);

        Message privateBackwardMsg = addMessage(privateOnly, support, false, "Internal backward #[" + ticketA.id + "]");
        addReference(privateBackwardMsg, privateOnly, CrossReferenceService.TARGET_TYPE_TICKET, ticketA.id);

        Message otherCoBackwardMsg = addMessage(otherCo, support, true, "Other company backward #[" + ticketA.id + "]");
        addReference(otherCoBackwardMsg, otherCo, CrossReferenceService.TARGET_TYPE_TICKET, ticketA.id);

        return new SeededTickets(ticketA.id, accessible.id, accessible.name, sameCoOther.id, sameCoOther.name,
                privateOnly.id, privateOnly.name, otherCo.id, otherCo.name, publicArticle.id, publicArticle.title,
                privateArticle.id, privateArticle.title);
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

    private record TicketFormIds(Long companyEntitlementId, Long versionId, Long categoryId) {
    }

    private TicketFormIds ensureTicketFormIds(Long ticketId) {
        Entitlement entitlement = ensureEntitlement("ApiRef Entitlement", "ApiRef Entitlement");
        Level level = ensureLevel("ApiRef Normal", "Normal", 1, "#336699");
        CompanyEntitlement companyEntitlement = QuarkusTransaction.requiringNew().call(() -> {
            Ticket t = Ticket.findById(ticketId);
            return ensureCompanyEntitlement(t.company, entitlement, level);
        });
        Version version = ensureVersion(entitlement, "1.0.0");
        ensureDefaultCategories();
        Category category = Category.findDefault();
        return new TicketFormIds(companyEntitlement.id, version.id, category.id);
    }

    @Test
    @TestSecurity(user = "apiref-super-a", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPERUSER_A_EMAIL),
            @Claim(key = "sub", value = "apiref-super-a") })
    void superuserMessagesAndCreateIgnoreForeignCompanyReferences() {
        SeededTickets seeded = seedCrossReferences();
        TicketFormIds formIds = ensureTicketFormIds(seeded.ticketAId());

        // Reply referencing both same-company and foreign-company tickets: only same-company is saved.
        RestAssured.given().redirects().follow(false)
                .multiPart("body",
                        "Reply mentioning #[" + seeded.sameCoOtherId() + "] and #[" + seeded.otherCompanyId() + "]")
                .post("/superuser/tickets/" + seeded.ticketAId() + "/messages").then().statusCode(303);

        // New ticket referencing both same-company and foreign-company tickets: only same-company is saved.
        RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "APIREF_SUPERUSER_CREATED_TITLE")
                .multiPart("message", "Initial #[" + seeded.accessibleId() + "] and #[" + seeded.otherCompanyId() + "]")
                .multiPart("companyEntitlementId", formIds.companyEntitlementId())
                .multiPart("categoryId", formIds.categoryId()).multiPart("affectsVersionId", formIds.versionId())
                .post("/superuser/tickets").then().statusCode(303);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket created = Ticket.find("title", "APIREF_SUPERUSER_CREATED_TITLE").firstResult();
            Assertions.assertNotNull(created);
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.accessibleId()));
            Assertions.assertEquals(0L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.otherCompanyId()));

            Ticket replyTicket = Ticket.findById(seeded.ticketAId());
            long foreignReplyRefs = CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    replyTicket, CrossReferenceService.TARGET_TYPE_TICKET, seeded.otherCompanyId());
            // seedCrossReferences adds 2 explicit foreign refs (publicMsg + privateMsg); reply must not add a 3rd.
            Assertions.assertEquals(2L, foreignReplyRefs);
        });
    }

    @Test
    @TestSecurity(user = "apiref-user-a", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = USER_A_EMAIL), @Claim(key = "sub", value = "apiref-user-a") })
    void userTicketCreationExtractsOnlyAccessibleReferences() {
        SeededTickets seeded = seedCrossReferences();
        TicketFormIds formIds = ensureTicketFormIds(seeded.ticketAId());

        RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "APIREF_USER_CREATED_TITLE")
                .multiPart("message",
                        "User ticket referencing #[" + seeded.accessibleId() + "], #[" + seeded.sameCoOtherId()
                                + "], #[" + seeded.otherCompanyId() + "], and $[" + seeded.publicArticleId() + "]")
                .multiPart("companyEntitlementId", formIds.companyEntitlementId())
                .multiPart("categoryId", formIds.categoryId()).multiPart("affectsVersionId", formIds.versionId())
                .post("/user/tickets").then().statusCode(303);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket created = Ticket.find("title", "APIREF_USER_CREATED_TITLE").firstResult();
            Assertions.assertNotNull(created);
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.accessibleId()));
            Assertions.assertEquals(0L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.sameCoOtherId()));
            Assertions.assertEquals(0L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.otherCompanyId()));
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_ARTICLE, seeded.publicArticleId()));
        });
    }

    @Test
    @TestSecurity(user = "apiref-super-a", roles = "superuser")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPERUSER_A_EMAIL),
            @Claim(key = "sub", value = "apiref-super-a") })
    void superuserGroupedTicketCreateIgnoresForeignCompanyReferences() {
        SeededTickets seeded = seedCrossReferences();
        TicketFormIds formIds = ensureTicketFormIds(seeded.ticketAId());
        String stackTrace = """
                java.lang.IllegalStateException: Grouped boom
                    at ai.mnemosyne_systems.Example.execute(Example.java:42)
                    at ai.mnemosyne_systems.EntryPoint.run(EntryPoint.java:18)
                """;

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket target = Ticket.findById(seeded.accessibleId());
            TicketGroupingService grouping = jakarta.enterprise.inject.spi.CDI.current()
                    .select(TicketGroupingService.class).get();
            grouping.registerStackTraces(target, null, grouping.extractStackTraces(stackTrace, List.of()));
        });

        String redirect = RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "APIREF_SUPERUSER_GROUPED_TITLE")
                .multiPart("message",
                        "Grouped #[" + seeded.sameCoOtherId() + "] and #[" + seeded.otherCompanyId() + "]\n"
                                + stackTrace)
                .multiPart("companyEntitlementId", formIds.companyEntitlementId())
                .multiPart("categoryId", formIds.categoryId()).multiPart("affectsVersionId", formIds.versionId())
                .post("/superuser/tickets").then().statusCode(303).extract().header("Location");
        Assertions.assertTrue(redirect.endsWith("/superuser/tickets/" + seeded.accessibleId() + "?grouped=1"),
                redirect);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket grouped = Ticket.findById(seeded.accessibleId());
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    grouped, CrossReferenceService.TARGET_TYPE_TICKET, seeded.sameCoOtherId()));
            Assertions.assertEquals(0L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    grouped, CrossReferenceService.TARGET_TYPE_TICKET, seeded.otherCompanyId()));
        });
    }

    @Test
    @TestSecurity(user = "apiref-support", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = SUPPORT_EMAIL),
            @Claim(key = "sub", value = "apiref-support") })
    void supportTicketCreationExtractsCrossReferencesFromInitialMessage() {
        SeededTickets seeded = seedCrossReferences();
        TicketFormIds formIds = ensureTicketFormIds(seeded.ticketAId());
        Long companyAId = QuarkusTransaction.requiringNew().call(() -> {
            Ticket t = Ticket.findById(seeded.ticketAId());
            return t.company.id;
        });

        RestAssured.given().redirects().follow(false).multiPart("status", "Open")
                .multiPart("title", "APIREF_SUPPORT_CREATED_TITLE")
                .multiPart("message",
                        "Support ticket referencing #[" + seeded.accessibleId() + "], #[" + seeded.otherCompanyId()
                                + "], and $[" + seeded.publicArticleId() + "]")
                .multiPart("companyId", companyAId).multiPart("companyEntitlementId", formIds.companyEntitlementId())
                .multiPart("categoryId", formIds.categoryId()).multiPart("affectsVersionId", formIds.versionId())
                .post("/support/tickets").then().statusCode(303);

        QuarkusTransaction.requiringNew().run(() -> {
            Ticket created = Ticket.find("title", "APIREF_SUPPORT_CREATED_TITLE").firstResult();
            Assertions.assertNotNull(created);
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.accessibleId()));
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_TICKET, seeded.otherCompanyId()));
            Assertions.assertEquals(1L, CrossReference.count("sourceTicket = ?1 and targetType = ?2 and targetId = ?3",
                    created, CrossReferenceService.TARGET_TYPE_ARTICLE, seeded.publicArticleId()));
        });
    }
}
