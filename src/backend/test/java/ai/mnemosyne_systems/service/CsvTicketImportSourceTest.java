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

class CsvTicketImportSourceTest {

    private final CsvTicketImportSource source = new CsvTicketImportSource();

    @Test
    void parsesUnquotedMidFieldDoubleQuotesWithoutCorruptingSubsequentFieldsOrRows() {
        List<TicketImportRow> rows = source.parse("""
                source_key,title,company,entitlement,status,initial_message
                INC-1,15" Monitor flickers,Acme,Gold,Open,User reports 15" display issue
                INC-2,27" Display dead,Beta,Silver,Closed,Replaced 27" panel
                INC-3,Dimensions 15" x 20",Gamma,Bronze,Open,Panel size 15"
                """.getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(3, rows.size());

        TicketImportRow first = rows.get(0);
        Assertions.assertEquals("INC-1", first.sourceKey());
        Assertions.assertEquals("15\" Monitor flickers", first.title());
        Assertions.assertEquals("Acme", first.company());
        Assertions.assertEquals("Gold", first.entitlement());
        Assertions.assertEquals("Open", first.status());
        Assertions.assertEquals("User reports 15\" display issue", first.initialMessage());

        TicketImportRow second = rows.get(1);
        Assertions.assertEquals("INC-2", second.sourceKey());
        Assertions.assertEquals("27\" Display dead", second.title());
        Assertions.assertEquals("Replaced 27\" panel", second.initialMessage());

        TicketImportRow third = rows.get(2);
        Assertions.assertEquals("INC-3", third.sourceKey());
        Assertions.assertEquals("Dimensions 15\" x 20\"", third.title());
        Assertions.assertEquals("Panel size 15\"", third.initialMessage());
    }

    @Test
    void parsesQuotedFieldsWithCommasNewlinesAndEscapedQuotes() {
        List<TicketImportRow> rows = source.parse("""
                source_key,title,company,entitlement,status,initial_message
                INC-3,"Error, ""timeout"" on\nlogin",Acme,Gold,Open,"Line 1\nLine 2"
                """.getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(1, rows.size());
        TicketImportRow row = rows.get(0);
        Assertions.assertEquals("Error, \"timeout\" on\nlogin", row.title());
        Assertions.assertEquals("Line 1\nLine 2", row.initialMessage());
    }

    @Test
    void rejectsUnterminatedQuotedField() {
        BadRequestException ex = Assertions.assertThrows(BadRequestException.class, () -> source.parse("""
                source_key,title,company,entitlement,status,initial_message
                INC-4,"Unterminated title,Acme,Gold,Open,Body
                """.getBytes(StandardCharsets.UTF_8)));

        Assertions.assertTrue(ex.getMessage().contains("unterminated"));
    }
}
