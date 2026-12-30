/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Article;
import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.response.ValidatableResponse;
import java.nio.charset.StandardCharsets;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AttachmentResourceTest extends AccessTestSupport {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0 };
    private static final byte[] HTML = "<html><script>alert(document.cookie)</script></html>"
            .getBytes(StandardCharsets.UTF_8);

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void attachmentDataServesOnlyPassiveTypesInline() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        Long companyId = ensureCompany("Attachment Serving Co");
        Ticket ticket = ensureTicket(companyId);
        Message message = ensureMessageWithBody(ticket, "Attachment serving message");

        Attachment html = ensureAttachment(message, "page.html", "text/html", HTML);
        downloaded(data(html), "page.html");

        Attachment svg = ensureAttachment(message, "logo.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                        .getBytes(StandardCharsets.UTF_8));
        downloaded(data(svg), "logo.svg");

        Attachment spoofed = ensureAttachment(message, "photo.png", "image/png", HTML);
        downloaded(data(spoofed), "photo.png");

        Attachment image = ensureAttachment(message, "diagram.png", "image/png", PNG);
        data(image).contentType("image/png").header("Content-Disposition", Matchers.startsWith("inline;"));

        Attachment cast = ensureAttachment(message, "session.cast", "application/x-asciinema",
                "{\"version\": 2, \"width\": 80, \"height\": 24}\n[0.1, \"o\", \"hi\"]\n"
                        .getBytes(StandardCharsets.UTF_8));
        data(cast).contentType("application/x-asciinema").header("Content-Disposition", Matchers.startsWith("inline;"));
    }

    @Test
    @TestSecurity(user = "user", roles = "user")
    @JwtSecurity(claims = { @Claim(key = "email", value = "user@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "user") })
    void articleAttachmentIsAccessibleToUsers() {
        ensureUser("user", "user@mnemosyne-systems.ai", User.TYPE_USER);
        Article article = ensureArticle("Zzz Attachment Guide", "guide", "## Guide");
        Attachment attachment = ensureArticleAttachment(article, "guide-diagram.png", "Guide text");

        RestAssured.given().redirects().follow(false).get("/attachments/" + attachment.id).then().statusCode(303)
                .header("Location", Matchers.endsWith("/attachments/" + attachment.id));
        data(attachment).body(Matchers.equalTo("Guide text"));
        RestAssured.given().get("/api/attachments/" + attachment.id).then().statusCode(200)
                .body("name", Matchers.equalTo("guide-diagram.png"))
                .body("backPath", Matchers.equalTo("/articles/" + article.id));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    @JwtSecurity(claims = { @Claim(key = "email", value = "admin@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "admin") })
    void categoryAttachmentIsAccessibleToAdmins() {
        ensureUser("admin", "admin@mnemosyne-systems.ai", User.TYPE_ADMIN);
        Category category = ensureCategory("Hardware", "Hardware notes", false);
        Attachment attachment = ensureCategoryAttachment(category, "hardware-spec.txt", "Category spec");

        RestAssured.given().redirects().follow(false).get("/attachments/" + attachment.id).then().statusCode(303)
                .header("Location", Matchers.endsWith("/attachments/" + attachment.id));
        data(attachment).body(Matchers.equalTo("Category spec"));
        RestAssured.given().get("/api/attachments/" + attachment.id).then().statusCode(200)
                .body("name", Matchers.equalTo("hardware-spec.txt"))
                .body("backPath", Matchers.equalTo("/categories/" + category.id));
    }

    @Test
    @TestSecurity(user = "support1", roles = "support")
    @JwtSecurity(claims = { @Claim(key = "email", value = "support1@mnemosyne-systems.ai"),
            @Claim(key = "sub", value = "support") })
    void categoryAttachmentReturnsNotFoundForNonAdmin() {
        ensureUser("support1", "support1@mnemosyne-systems.ai", User.TYPE_SUPPORT);
        Category category = ensureCategory("Internal Cat", "Internal category", false);
        Attachment attachment = ensureCategoryAttachment(category, "secret-spec.txt", "Admin only");

        RestAssured.given().get("/attachments/" + attachment.id + "/data").then().statusCode(404);
        RestAssured.given().get("/attachments/" + attachment.id).then().statusCode(404);
        RestAssured.given().get("/api/attachments/" + attachment.id).then().statusCode(404);
    }

    private ValidatableResponse data(Attachment attachment) {
        return RestAssured.given().get("/attachments/" + attachment.id + "/data").then().statusCode(200)
                .header("X-Content-Type-Options", "nosniff").header("Content-Security-Policy", "sandbox");
    }

    private void downloaded(ValidatableResponse response, String name) {
        response.contentType("application/octet-stream").header("Content-Disposition",
                Matchers.equalTo("attachment; filename*=UTF-8''" + name));
    }
}
