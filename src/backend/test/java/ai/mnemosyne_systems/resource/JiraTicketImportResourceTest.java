/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Entitlement;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.TicketImportRecord;
import ai.mnemosyne_systems.model.User;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.response.ValidatableResponse;
import java.nio.charset.StandardCharsets;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

@QuarkusTest
class JiraTicketImportResourceTest extends AccessTestSupport {

    @Test
    @TestSecurity(user = "jira-support", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "jira-support@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "jira-support") })
    void importsJiraRowsAndSkipsPreviouslyImportedKeys() {
        CompanyEntitlement destination = destination("Jira import");
        String csv = """
                "Work item key",Summary,Work item type,Status,Description,Comment,Comment
                QA-131,"Example, with comma",Story,In Progress,"First line
                Second line",Ignored comment,Another comment
                QA-132,Task title,Task,To Do,,,
                QA-133,Bug title,Bug,Done,,,
                QA-134,Feature title,New Feature,Open,,,
                ,Missing key,Story,Open,,,
                """;

        RestAssured.get("/api/ticket-imports/bootstrap").then().statusCode(200)
                .body("formats.find { it.id == 'jira' }.submitPath", Matchers.equalTo("/api/ticket-imports/jira"));
        submit("\uFEFF" + csv, destination.company.id, destination.id).statusCode(200)
                .body("sourceType", Matchers.equalTo("jira")).body("createdCount", Matchers.equalTo(4))
                .body("failedCount", Matchers.equalTo(1));

        TicketImportRecord story = TicketImportRecord.find("sourceSystem = ?1 and sourceKey = ?2", "jira", "QA-131")
                .firstResult();
        Assertions.assertEquals("Example, with comma", story.ticket.title);
        Assertions.assertEquals("In Progress", story.ticket.status);
        Assertions.assertEquals("Question", story.ticket.category.name);
        Assertions.assertEquals(destination.company.id, story.ticket.company.id);
        Assertions.assertEquals(destination.id, story.ticket.companyEntitlement.id);
        Message message = Message.find("ticket = ?1", story.ticket).firstResult();
        Assertions.assertTrue(message.body.contains("First line\nSecond line"));
        Assertions.assertFalse(message.body.contains("Ignored comment"));
        assertStatusAndCategory("QA-132", "Open", "Question");
        assertStatusAndCategory("QA-133", "Closed", "Bug");
        assertStatusAndCategory("QA-134", "Open", "Feature");

        submit("Issue key,Summary,Issue Type,Status\nqa-131,Duplicate,Story,Open\n", destination.company.id,
                destination.id).statusCode(200).body("skippedCount", Matchers.equalTo(1)).body("createdCount",
                        Matchers.equalTo(0));
    }

    @Test
    @TestSecurity(user = "jira-support", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "jira-support@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "jira-support") })
    void rejectsMissingHeaderAndEntitlementFromAnotherCompany() {
        CompanyEntitlement destination = destination("Jira destination");
        CompanyEntitlement other = destination("Other Jira destination");
        submit("Issue key,Summary,Status\nQA-135,Invalid,Open\n", destination.company.id, destination.id)
                .statusCode(400).body(Matchers.containsString("Issue Type"));
        submit("Issue key,Summary,Issue Type,Status\nQA-135,Invalid,Story,Open\n", destination.company.id, other.id)
                .statusCode(400).body(Matchers.containsString("Entitlement not found"));
        submit("", destination.company.id, destination.id).statusCode(400)
                .body(Matchers.containsString("Jira CSV file is required"));
    }

    @Test
    @TestSecurity(user = "jira-user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = "jira-user@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "jira-user") })
    void nonSupportUserCannotImportJira() {
        ensureUser("jira-user", "jira-user@mnemosyne-systems.ai", User.TYPE_USER);
        RestAssured.given().redirects().follow(false).contentType("multipart/form-data")
                .multiPart("file", "jira.csv",
                        "Issue key,Summary,Issue Type,Status\nQA-136,Denied,Story,Open\n"
                                .getBytes(StandardCharsets.UTF_8),
                        "text/csv")
                .multiPart("companyId", "1").multiPart("companyEntitlementId", "1").post("/api/ticket-imports/jira")
                .then().statusCode(403);
    }

    private void assertStatusAndCategory(String key, String status, String category) {
        TicketImportRecord record = TicketImportRecord.find("sourceSystem = ?1 and sourceKey = ?2", "jira", key)
                .firstResult();
        Assertions.assertEquals(status, record.ticket.status);
        Assertions.assertEquals(category, record.ticket.category.name);
    }

    private ValidatableResponse submit(String csv, Long companyId, Long entitlementId) {
        return RestAssured.given().contentType("multipart/form-data")
                .multiPart("file", "jira.csv", csv.getBytes(StandardCharsets.UTF_8), "text/csv")
                .multiPart("companyId", companyId.toString())
                .multiPart("companyEntitlementId", entitlementId.toString()).post("/api/ticket-imports/jira").then();
    }

    private CompanyEntitlement destination(String name) {
        ensureUser("jira-support", "jira-support@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        Entitlement entitlement = ensureEntitlement(name + " entitlement", "Jira import");
        Company company = Company.findById(ensureCompany(name));
        return ensureCompanyEntitlement(company, entitlement, ensureLevel(name + " level", "Jira import", 60, "White"));
    }
}
