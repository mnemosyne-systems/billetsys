/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DatabaseSchemaTest {

    @Test
    void repeatableSchemaAppliesToFreshAndPreFlywayDatabases() throws Exception {
        String url = "jdbc:h2:mem:rschema_test;DB_CLOSE_DELAY=-1";
        Flyway flyway = Flyway.configure().dataSource(url, "sa", "sa").baselineOnMigrate(true).baselineVersion("0")
                .locations("classpath:db/migration").load();

        Assertions.assertEquals(1, flyway.migrate().migrationsExecuted);
        Assertions.assertEquals(0, flyway.migrate().migrationsExecuted);

        try (Connection conn = DriverManager.getConnection(url, "sa", "sa");
                Statement st = conn.createStatement()) {
            st.execute("DROP ALL OBJECTS");
            st.execute("CREATE TABLE countries (code varchar(3) not null, id bigint generated always as identity, "
                    + "name varchar(255) not null, primary key (id))");
            st.execute("CREATE TABLE timezones (country_id bigint not null, id bigint generated always as identity, "
                    + "name varchar(255) not null, primary key (id))");
            st.execute("CREATE TABLE users (active boolean default true not null, page_size integer, "
                    + "country_id bigint, id bigint generated always as identity, timezone_id bigint, "
                    + "email varchar(255) not null, email_format varchar(255), full_name varchar(255), "
                    + "keycloak_id varchar(255), logo_base64 text, message_sort_direction varchar(255), "
                    + "name varchar(255) not null, password_hash varchar(255), phone_extension varchar(255), "
                    + "phone_number varchar(255), social varchar(255), user_type varchar(255) not null, "
                    + "primary key (id))");
            st.execute("INSERT INTO users (email, name, user_type) VALUES ('user@example.com', 'user', 'user')");

            Flyway existing = Flyway.configure().dataSource(url, "sa", "sa").baselineOnMigrate(true)
                    .baselineVersion("0").locations("classpath:db/migration").load();
            Assertions.assertTrue(existing.migrate().migrationsExecuted >= 1);
            Assertions.assertEquals(0, existing.migrate().migrationsExecuted);

            try (ResultSet rs = st.executeQuery("SELECT email, preferred_language FROM users")) {
                Assertions.assertTrue(rs.next());
                Assertions.assertEquals("user@example.com", rs.getString(1));
                Assertions.assertNull(rs.getString(2));
            }
        }
    }
}
