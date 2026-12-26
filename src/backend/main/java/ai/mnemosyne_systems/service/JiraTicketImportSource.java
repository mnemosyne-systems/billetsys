/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class JiraTicketImportSource implements TicketImportSource {

    public static final List<String> REQUIRED_COLUMNS = List.of("Issue key", "Summary", "Issue Type", "Status");
    public static final List<String> OPTIONAL_COLUMNS = List.of("Description");

    private static final Set<String> KNOWN_COLUMNS = Set.of("issue key", "work item key", "summary", "issue type",
            "work item type", "status", "description");

    @Override
    public String sourceType() {
        return "jira";
    }

    @Override
    public List<TicketImportRow> parse(byte[] data) {
        if (data == null || data.length == 0) {
            throw new BadRequestException("Jira CSV file is required");
        }
        if (data.length > MAX_IMPORT_BYTES) {
            throw new BadRequestException("Jira CSV file must be 5 MB or smaller");
        }
        String csv = new String(data, StandardCharsets.UTF_8);
        List<List<String>> rows = CsvImportRows.parse(csv.startsWith("\uFEFF") ? csv.substring(1) : csv);
        if (rows.isEmpty()) {
            throw new BadRequestException("CSV header is required");
        }
        Map<String, Integer> header = CsvImportRows.headerIndexes(rows.getFirst(), KNOWN_COLUMNS);
        header.computeIfAbsent("issue key", key -> header.get("work item key"));
        header.computeIfAbsent("issue type", key -> header.get("work item type"));
        for (String required : REQUIRED_COLUMNS) {
            if (!header.containsKey(CsvImportRows.normalizeHeader(required))) {
                throw new BadRequestException("CSV header is missing required column: " + required);
            }
        }
        List<TicketImportRow> result = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (CsvImportRows.isBlankRow(row)) {
                continue;
            }
            String key = CsvImportRows.value(row, header, "issue key");
            String type = CsvImportRows.value(row, header, "issue type");
            String status = CsvImportRows.value(row, header, "status");
            String description = CsvImportRows.value(row, header, "description");
            String sourceKey = key == null ? null : key.toUpperCase(Locale.ROOT);
            String message = "Imported from Jira issue " + (sourceKey == null ? "" : sourceKey)
                    + (type == null ? "" : "\nIssue type: " + type) + (status == null ? "" : "\nStatus: " + status)
                    + (description == null ? "" : "\n\n" + description);
            result.add(new TicketImportRow(i + 1, sourceType(), sourceKey, CsvImportRows.value(row, header, "summary"),
                    null, null, mapStatus(status), message, null, mapCategory(type), null, null));
        }
        return result;
    }

    private static String mapStatus(String status) {
        return switch (status == null ? "" : status.toLowerCase(Locale.ROOT)) {
            case "closed", "done", "resolved" -> "Closed";
            case "in progress" -> "In Progress";
            default -> "Open";
        };
    }

    private static String mapCategory(String type) {
        return switch (type == null ? "" : type.toLowerCase(Locale.ROOT)) {
            case "bug" -> "Bug";
            case "feature", "new feature" -> "Feature";
            case "task", "story" -> "Question";
            default -> null;
        };
    }
}
