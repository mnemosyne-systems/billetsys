/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class DatabaseMigrationTest {

    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18-alpine");

    @Test
    void freshDatabaseHasTheReleaseSchemaAndRestartDoesNotReapplyMigrations() throws Exception {
        try (Connection connection = connection("fresh")) {
            Flyway flyway = flyway("fresh", false);
            Assertions.assertEquals(1, Flyway.configure().configuration(flyway.getConfiguration()).target("1").load()
                    .migrate().migrationsExecuted);
            Map<String, List<String>> tables = columns(connection);
            Assertions.assertTrue(tables.containsKey("tickets"));
            Assertions.assertTrue(tables.containsKey("attachments"));
            Assertions.assertEquals(List.of(), rows(connection, "SELECT id FROM users"));
            // Compare every column, constraint and index with an independent 0.4.0 export.
            try (Connection release = connection("release")) {
                executeResource(release, "db/legacy/0.4.0-schema.sql");
                Assertions.assertEquals(schema(release), schema(connection));
            }
            flyway.migrate();
            Assertions.assertEquals(List.of("2|YES"),
                    rows(connection,
                            "SELECT character_maximum_length, is_nullable FROM information_schema.columns "
                                    + "WHERE table_schema = current_schema() AND table_name = 'users' "
                                    + "AND column_name = 'preferred_language'"));
            Assertions.assertEquals(0, flyway.migrate().migrationsExecuted);
        }
    }

    @Test
    void existingReleaseDataAndIdentitiesSurviveBaseliningAndLaterMigrations() throws Exception {
        try (Connection connection = connection("legacy")) {
            executeResource(connection, "db/legacy/0.4.0-schema.sql");
            executeResource(connection, "db/legacy/0.4.0-data.sql");
            Map<String, List<String>> originalColumns = columns(connection);
            Map<String, List<String>> originalData = data(connection, originalColumns);
            Assertions.assertTrue(originalData.values().stream().allMatch(rows -> !rows.isEmpty()),
                    "The upgrade fixture must exercise every release table");
            Map<String, List<String>> originalSequences = sequences(connection);

            Flyway flyway = flyway("legacy", true);
            Assertions.assertTrue(flyway.migrate().migrationsExecuted > 0);
            Assertions.assertEquals(List.of("1|BASELINE", "2|SQL", "999|SQL"), rows(connection,
                    "SELECT version, type FROM flyway_schema_history WHERE version IN ('1', '2', '999') ORDER BY installed_rank"));
            Assertions.assertEquals(List.of("1"), rows(connection, "SELECT id FROM migration_probe"));
            Assertions.assertEquals(originalData, data(connection, originalColumns));
            Assertions.assertEquals(originalSequences, sequences(connection));
            Assertions.assertEquals(List.of("null"), rows(connection, "SELECT preferred_language FROM users"));
            Assertions.assertEquals(0, flyway.migrate().migrationsExecuted);
            Assertions.assertEquals(originalData, data(connection, originalColumns));

            Assertions.assertEquals(List.of("2"), rows(connection,
                    "INSERT INTO articles (title, body) VALUES ('After upgrade', 'New content') RETURNING id"));
            Assertions.assertThrows(SQLException.class, () -> rows(connection,
                    "INSERT INTO messages (ticket_id, date, body) VALUES (-1, CURRENT_TIMESTAMP, 'Invalid reference') RETURNING id"));
        }
    }

    @Test
    void adoptsDatabasesThatAlreadyHaveLocalizationWithoutOverwritingPreferences() throws Exception {
        try (Connection connection = connection("localized")) {
            executeResource(connection, "db/legacy/0.4.0-schema.sql");
            executeResource(connection, "db/legacy/0.4.0-data.sql");
            // #267 may reach an installation while Hibernate update still manages its schema.
            try (var statement = connection.createStatement()) {
                statement.execute("ALTER TABLE users ADD COLUMN preferred_language varchar(2)");
                statement.execute("UPDATE users SET preferred_language = 'de'");
            }
            Map<String, List<String>> originalColumns = columns(connection);
            Map<String, List<String>> originalData = data(connection, originalColumns);
            Map<String, List<String>> originalSequences = sequences(connection);
            Flyway flyway = flyway("localized", false);

            Assertions.assertTrue(flyway.migrate().migrationsExecuted > 0);
            Assertions.assertEquals(List.of("1|BASELINE", "2|SQL"), rows(connection,
                    "SELECT version, type FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank"));
            Assertions.assertEquals(List.of("de"), rows(connection, "SELECT preferred_language FROM users"));
            Assertions.assertEquals(originalData, data(connection, originalColumns));
            Assertions.assertEquals(originalSequences, sequences(connection));
            Assertions.assertEquals(0, flyway.migrate().migrationsExecuted);
            Assertions.assertEquals(originalData, data(connection, originalColumns));
        }
    }

    private Flyway flyway(String schema, boolean includeNextMigration) {
        return Flyway.configure().dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
                .schemas(schema).defaultSchema(schema).baselineOnMigrate(true).baselineVersion("1")
                .locations(
                        includeNextMigration ? new String[] { "classpath:db/migration", "classpath:db/next-migration" }
                                : new String[] { "classpath:db/migration" })
                .load();
    }

    private Connection connection(String schema) throws SQLException {
        Connection connection = DriverManager.getConnection(DATABASE.getJdbcUrl(), DATABASE.getUsername(),
                DATABASE.getPassword());
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        connection.setSchema(schema);
        return connection;
    }

    private void executeResource(Connection connection, String resource) throws IOException, SQLException {
        try (var input = getClass().getClassLoader().getResourceAsStream(resource)) {
            Assertions.assertNotNull(input, resource);
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            try (var statement = connection.createStatement()) {
                for (String command : sql.split(";")) {
                    if (!command.isBlank()) {
                        statement.execute(command);
                    }
                }
            }
        }
    }

    private Map<String, List<String>> columns(Connection connection) throws SQLException {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        try (var statement = connection.createStatement();
                var result = statement.executeQuery(
                        "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = current_schema() "
                                + "AND table_name <> 'flyway_schema_history' ORDER BY table_name, ordinal_position")) {
            while (result.next()) {
                columns.computeIfAbsent(result.getString(1), ignored -> new ArrayList<>()).add(result.getString(2));
            }
        }
        return columns;
    }

    private Map<String, List<String>> data(Connection connection, Map<String, List<String>> columns)
            throws SQLException {
        Map<String, List<String>> data = new LinkedHashMap<>();
        for (var table : columns.entrySet()) {
            data.put(table.getKey(), rows(connection, "SELECT row_to_json(original)::text FROM (SELECT "
                    + String.join(", ", table.getValue()) + " FROM " + table.getKey() + ") original ORDER BY 1"));
        }
        return data;
    }

    private Map<String, List<String>> sequences(Connection connection) throws SQLException {
        Map<String, List<String>> sequences = new LinkedHashMap<>();
        for (String name : rows(connection,
                "SELECT sequencename FROM pg_sequences WHERE schemaname = current_schema() ORDER BY sequencename")) {
            sequences.put(name, rows(connection, "SELECT last_value, is_called FROM " + name));
        }
        return sequences;
    }

    private Map<String, List<String>> schema(Connection connection) throws SQLException {
        Map<String, List<String>> schema = new LinkedHashMap<>();
        schema.put("columns",
                rows(connection, "SELECT table_name, column_name, data_type, is_nullable, character_maximum_length, "
                        + "numeric_precision, numeric_scale, datetime_precision, column_default, is_identity, identity_generation "
                        + "FROM information_schema.columns WHERE table_schema = current_schema() "
                        + "AND table_name <> 'flyway_schema_history' ORDER BY table_name, ordinal_position"));
        schema.put("constraints",
                rows(connection, "SELECT c.relname, pg_get_constraintdef(k.oid) FROM pg_constraint k "
                        + "JOIN pg_class c ON c.oid = k.conrelid JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "WHERE n.nspname = current_schema() AND c.relname <> 'flyway_schema_history' ORDER BY 1, 2"));
        schema.put("indexes",
                rows(connection, "SELECT tablename, replace(indexdef, current_schema() || '.', '') FROM pg_indexes "
                        + "WHERE schemaname = current_schema() AND tablename <> 'flyway_schema_history' ORDER BY 1, 2"));
        return schema;
    }

    private List<String> rows(Connection connection, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            while (result.next()) {
                List<String> values = new ArrayList<>();
                for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
                    values.add(String.valueOf(result.getString(i)));
                }
                rows.add(String.join("|", values));
            }
        }
        return rows;
    }
}
