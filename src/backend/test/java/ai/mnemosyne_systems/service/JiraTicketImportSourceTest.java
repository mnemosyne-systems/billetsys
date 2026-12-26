/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import jakarta.ws.rs.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class JiraTicketImportSourceTest {

    private final JiraTicketImportSource source = new JiraTicketImportSource();

    @Test
    void mapsClassicAndWorkItemHeadersAndNormalizesKeys() {
        List<TicketImportRow> rows = source.parse(("""
                \uFEFFWork item key,Summary,Work item type,Status,Description
                qa-131,Task item,Task,To Do,First paragraph
                QA-132,Story item,Story,In Progress,
                QA-133,Bug item,Bug,Done,Bug details
                QA-134,Feature item,New Feature,Resolved,
                QA-135,Other item,Epic,Closed,
                """).getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(5, rows.size());

        TicketImportRow first = rows.get(0);
        Assertions.assertEquals(2, first.rowNumber());
        Assertions.assertEquals("jira", first.sourceSystem());
        Assertions.assertEquals("QA-131", first.sourceKey());
        Assertions.assertEquals("Task item", first.title());
        Assertions.assertEquals("Open", first.status());
        Assertions.assertEquals("Question", first.category());
        Assertions.assertEquals("Imported from Jira issue QA-131\nIssue type: Task\nStatus: To Do\n\nFirst paragraph",
                first.initialMessage());

        Assertions.assertEquals("In Progress", rows.get(1).status());
        Assertions.assertEquals("Question", rows.get(1).category());
        Assertions.assertEquals("Imported from Jira issue QA-132\nIssue type: Story\nStatus: In Progress",
                rows.get(1).initialMessage());

        Assertions.assertEquals("Closed", rows.get(2).status());
        Assertions.assertEquals("Bug", rows.get(2).category());

        Assertions.assertEquals("Closed", rows.get(3).status());
        Assertions.assertEquals("Feature", rows.get(3).category());

        Assertions.assertEquals("Closed", rows.get(4).status());
        Assertions.assertNull(rows.get(4).category());
    }

    @Test
    void rejectsEmptyPayloadAndMissingRequiredHeaders() {
        Assertions.assertThrows(BadRequestException.class, () -> source.parse(new byte[0]));
        Assertions.assertThrows(BadRequestException.class, () -> source.parse(null));

        BadRequestException missingStatus = Assertions.assertThrows(BadRequestException.class,
                () -> source.parse("Issue key,Summary,Issue Type\nQA-1,Test,Bug\n".getBytes(StandardCharsets.UTF_8)));
        Assertions.assertTrue(missingStatus.getMessage().contains("Status"));

        BadRequestException missingKey = Assertions.assertThrows(BadRequestException.class,
                () -> source.parse("Summary,Issue Type,Status\nTest,Bug,Open\n".getBytes(StandardCharsets.UTF_8)));
        Assertions.assertTrue(missingKey.getMessage().contains("Issue key"));
    }

    @Test
    void rejectsOversizedFileAndSkipsBlankRows() {
        byte[] oversized = new byte[TicketImportSource.MAX_IMPORT_BYTES + 1];
        Assertions.assertThrows(BadRequestException.class, () -> source.parse(oversized));

        List<TicketImportRow> rows = source.parse("""
                Issue key,Summary,Issue Type,Status

                QA-200,Non-blank row,Feature,Open
                ,,,
                """.getBytes(StandardCharsets.UTF_8));
        Assertions.assertEquals(1, rows.size());
        Assertions.assertEquals("QA-200", rows.get(0).sourceKey());
    }
}
