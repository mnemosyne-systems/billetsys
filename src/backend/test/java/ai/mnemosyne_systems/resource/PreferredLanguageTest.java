/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.User;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.jwt.Claim;
import io.quarkus.test.security.jwt.JwtSecurity;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

@QuarkusTest
@TestSecurity(user = "language-user", roles = "user")
@JwtSecurity(claims = { @Claim(key = "email", value = "language-user@example.com"),
        @Claim(key = "sub", value = "language-user") })
class PreferredLanguageTest extends AccessTestSupport {

    @Test
    void languagePersistsInProfileAndSessionAndSurvivesLegacyUpdates() {
        ensureUser("language-user", "language-user@example.com", User.TYPE_USER);
        try {
            for (String language : new String[] { "de", "en" }) {
                RestAssured.given().contentType(ContentType.JSON).body(
                        "{\"name\":\"language-user\",\"email\":\"language-user@example.com\",\"preferredLanguage\":\""
                                + language + "\"}")
                        .post("/api/profile").then().statusCode(200)
                        .body("preferredLanguage", Matchers.equalTo(language));
                RestAssured.given().get("/api/profile").then().statusCode(200).body("preferredLanguage",
                        Matchers.equalTo(language));
                RestAssured.given().get("/api/app/session").then().statusCode(200).body("preferredLanguage",
                        Matchers.equalTo(language));
                RestAssured.given().contentType(ContentType.JSON)
                        .body("{\"name\":\"language-user\",\"email\":\"language-user@example.com\"}")
                        .post("/api/profile").then().statusCode(200)
                        .body("preferredLanguage", Matchers.equalTo(language));
            }
        } finally {
            setUserLanguage("language-user@example.com", null);
        }
    }

    @Test
    void unsupportedLanguageRejectsTheEntireProfileUpdate() {
        ensureUser("language-user", "language-user@example.com", User.TYPE_USER);
        setUserLanguage("language-user@example.com", "de");
        try {
            RestAssured.given().contentType(ContentType.JSON)
                    .body("{\"name\":\"language-user\",\"email\":\"changed@example.com\",\"preferredLanguage\":\"fr\"}")
                    .post("/api/profile").then().statusCode(400);
            RestAssured.given().get("/api/profile").then().statusCode(200)
                    .body("preferredLanguage", Matchers.equalTo("de"))
                    .body("email", Matchers.equalTo("language-user@example.com"));
        } finally {
            setUserLanguage("language-user@example.com", null);
        }
    }

    @Test
    void validationResponsesUseTheSavedLanguageWithEnglishFallback() {
        ensureUser("language-user", "language-user@example.com", User.TYPE_USER);
        try {
            for (String language : new String[] { "de", "en", "fr", null }) {
                setUserLanguage("language-user@example.com", language);
                RestAssured.given().header("Accept-Language", "en").get("/api/missing-localization-test-route").then()
                        .statusCode(404).body(Matchers
                                .containsString("de".equals(language) ? "Seite nicht gefunden" : "Page not found"));

                RestAssured.given().header("Accept-Language", "en").get("/api/availability/company").then()
                        .statusCode(400)
                        .body(Matchers.equalTo("de".equals(language) ? "Der Benutzer gehört keinem Unternehmen an"
                                : "User does not belong to a company"));

                RestAssured.given().header("Accept-Language", "en").contentType(ContentType.JSON)
                        .body("{\"name\":\"\"}").post("/api/profile").then().statusCode(400)
                        .contentType(ContentType.TEXT).body(Matchers.equalTo(
                                "de".equals(language) ? "Der Benutzername ist erforderlich" : "Username is required"));

                RestAssured.given().header("Accept-Language", "en").contentType(ContentType.JSON)
                        .body("{\"name\":\"language-user\",\"preferredLanguage\":\"fr\"}").post("/api/profile").then()
                        .statusCode(400).contentType(ContentType.TEXT).body(Matchers.equalTo(
                                "de".equals(language) ? "Nicht unterstützte Sprache" : "Unsupported language"));

                RestAssured.given().header("Accept-Language", "en").contentType(ContentType.JSON)
                        .body("{\"oldPassword\":\"\",\"newPassword\":\"secret\",\"confirmPassword\":\"secret\"}")
                        .post("/api/profile/password").then().statusCode(400).contentType(ContentType.TEXT)
                        .body(Matchers.equalTo("de".equals(language) ? "Das alte Passwort ist erforderlich"
                                : "Old password is required"));
            }
        } finally {
            setUserLanguage("language-user@example.com", null);
        }
    }

    @Test
    @TestSecurity(user = "language-tam", roles = "tam")
    @JwtSecurity(claims = { @Claim(key = "email", value = "language-tam@example.com"),
            @Claim(key = "sub", value = "language-tam") })
    void rssFeedsAndAvailabilityValidationUseViewerPreferredLanguage() {
        ensureUser("language-tam", "language-tam@example.com", User.TYPE_TAM);
        Long companyId = ensureCompany("Language RSS Co");
        ensureCompanyUsers(companyId, "language-tam@example.com");
        ensureTicket(companyId);
        try {
            setUserLanguage("language-tam@example.com", "de");
            RestAssured.given().header("Accept-Language", "en").contentType(ContentType.JSON)
                    .body("{\"startDate\":\"2026-05-10\",\"endDate\":\"2026-05-05\"}").post("/api/availability").then()
                    .statusCode(400).contentType(ContentType.TEXT)
                    .body(Matchers.equalTo("Das Enddatum darf nicht vor dem Startdatum liegen"));

            String germanFeed = RestAssured.given().get("/rss/tam").then().statusCode(200).extract().asString();
            org.junit.jupiter.api.Assertions.assertTrue(germanFeed.contains("<title>TAM-Ticket-Feed</title>"));
            org.junit.jupiter.api.Assertions.assertTrue(germanFeed.contains("<language>de</language>"));
            org.junit.jupiter.api.Assertions.assertTrue(germanFeed.contains("Status: Zugewiesen"));
            org.junit.jupiter.api.Assertions.assertTrue(germanFeed.contains("Unternehmen: Language RSS Co"));

            setUserLanguage("language-tam@example.com", "en");
            RestAssured.given().header("Accept-Language", "de").contentType(ContentType.JSON)
                    .body("{\"startDate\":\"2026-05-10\",\"endDate\":\"2026-05-05\"}").post("/api/availability").then()
                    .statusCode(400).contentType(ContentType.TEXT)
                    .body(Matchers.equalTo("End date cannot be before start date"));

            String englishFeed = RestAssured.given().get("/rss/tam").then().statusCode(200).extract().asString();
            org.junit.jupiter.api.Assertions.assertTrue(englishFeed.contains("<title>TAM tickets feed</title>"));
            org.junit.jupiter.api.Assertions.assertTrue(englishFeed.contains("<language>en-us</language>"));
            org.junit.jupiter.api.Assertions.assertTrue(englishFeed.contains("Status: Assigned"));
            org.junit.jupiter.api.Assertions.assertTrue(englishFeed.contains("Company: Language RSS Co"));
        } finally {
            setUserLanguage("language-tam@example.com", null);
        }
    }

}
