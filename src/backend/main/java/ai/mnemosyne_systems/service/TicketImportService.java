/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketImportBatch;
import ai.mnemosyne_systems.model.TicketImportRecord;
import ai.mnemosyne_systems.model.User;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@ApplicationScoped
public class TicketImportService {

    @Inject
    CsvTicketImportSource csvSource;

    @Inject
    BugzillaTicketImportSource bugzillaSource;

    @Inject
    JiraTicketImportSource jiraSource;

    @Inject
    TicketCreationService ticketCreationService;

    @Inject
    TicketImportService self;

    public TicketImportSummary importCsv(byte[] data, String fileName, User actor) {
        return importRows(csvSource, csvSource.parse(data), fileName, actor);
    }

    public TicketImportSummary importBugzilla(byte[] data, String fileName, User actor, Long companyId,
            Long companyEntitlementId, String timezone, String baseUrl) {
        Company company = requireCompany(companyId);
        CompanyEntitlement entitlement = requireEntitlement(company, companyEntitlementId);
        List<TicketImportRow> rows = bugzillaSource.parse(data, parseTimezone(timezone), baseUrl);
        return importRows(bugzillaSource, rows, fileName, actor, new ImportSelection(company, entitlement));
    }

    public TicketImportSummary importJira(byte[] data, String fileName, User actor, Long companyId,
            Long companyEntitlementId) {
        Company company = requireCompany(companyId);
        CompanyEntitlement entitlement = requireEntitlement(company, companyEntitlementId);
        return importRows(jiraSource, jiraSource.parse(data), fileName, actor,
                new ImportSelection(company, entitlement));
    }

    TicketImportSummary importRows(TicketImportSource source, List<TicketImportRow> rows, String fileName, User actor) {
        return importRows(source, rows, fileName, actor, null);
    }

    TicketImportSummary importRows(TicketImportSource source, List<TicketImportRow> rows, String fileName, User actor,
            ImportSelection selection) {
        TicketImportBatch batch = self.startBatch(source.sourceType(), fileName, actor);
        int createdCount = 0;
        int skippedCount = 0;
        int failedCount = 0;

        List<TicketImportResult> results = new ArrayList<>();
        for (TicketImportRow row : rows) {
            String sourceSystem = sourceIdentity(row.sourceSystem(), batch.sourceType);
            String sourceKey = sourceIdentity(row.sourceKey(), "__missing_source_key_row_" + row.rowNumber());
            TicketImportResult result;
            try {
                result = self.importRow(batch.id, row, actor, selection);
            } catch (RuntimeException ex) {
                result = self.recordRowFailure(batch.id, row, sourceSystem, sourceKey, ex);
            }
            results.add(result);
            if (TicketImportRecord.RESULT_CREATED.equals(result.result())) {
                createdCount++;
            } else if (TicketImportRecord.RESULT_SKIPPED.equals(result.result())) {
                skippedCount++;
            } else {
                failedCount++;
            }
        }
        TicketImportBatch completed = self.completeBatch(batch.id, createdCount, skippedCount, failedCount);
        return new TicketImportSummary(completed.id, completed.sourceType, completed.fileName, completed.status,
                rows.size(), completed.createdCount, completed.skippedCount, completed.failedCount, results);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    TicketImportBatch startBatch(String sourceType, String fileName, User actor) {
        TicketImportBatch batch = new TicketImportBatch();
        batch.sourceType = sourceType;
        batch.fileName = fileName;
        batch.actor = actor;
        batch.startedAt = LocalDateTime.now();
        batch.status = "Running";
        batch.persist();
        return batch;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    TicketImportBatch completeBatch(Long batchId, int createdCount, int skippedCount, int failedCount) {
        TicketImportBatch batch = TicketImportBatch.findById(batchId);
        batch.createdCount = createdCount;
        batch.skippedCount = skippedCount;
        batch.failedCount = failedCount;
        batch.completedAt = LocalDateTime.now();
        batch.status = batchStatus(batch);
        return batch;
    }

    private String batchStatus(TicketImportBatch batch) {
        if (batch.failedCount > 0 && batch.createdCount == 0 && batch.skippedCount == 0) {
            return TicketImportBatch.STATUS_FAILED;
        }
        if (batch.failedCount > 0) {
            return TicketImportBatch.STATUS_COMPLETED_WITH_ERRORS;
        }
        return TicketImportBatch.STATUS_COMPLETED;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    TicketImportResult importRow(Long batchId, TicketImportRow row, User actor, ImportSelection selection) {
        TicketImportBatch batch = TicketImportBatch.findById(batchId);
        String sourceSystem = sourceIdentity(row.sourceSystem(), batch.sourceType);
        String sourceKey = sourceIdentity(row.sourceKey(), "__missing_source_key_row_" + row.rowNumber());
        sourceKey = normalizeRequired(row.sourceKey(), "Source key is required");
        TicketImportRecord existing = TicketImportRecord
                .find("sourceSystem = ?1 and sourceKey = ?2 and result = ?3 order by id asc", sourceSystem, sourceKey,
                        TicketImportRecord.RESULT_CREATED)
                .firstResult();
        if (existing != null && existing.ticket != null) {
            TicketImportRecord record = record(batch, row, sourceSystem, sourceKey, TicketImportRecord.RESULT_SKIPPED,
                    existing.ticket, "Duplicate source ticket");
            return toResult(record);
        }
        String title = normalizeRequired(row.title(), "Title is required");
        String initialMessage = normalizeRequired(row.initialMessage(), "Initial message is required");
        Company company = selection == null ? resolveCompany(row.company()) : selection.company();
        CompanyEntitlement entitlement = selection == null ? resolveEntitlement(company, row.entitlement())
                : selection.entitlement();
        Category category = resolveCategory(row.category());
        User requester = resolveRequester(row.requesterEmail(), actor);
        String status = row.status() == null || row.status().isBlank() ? "Open" : row.status().trim();
        Ticket ticket = ticketCreationService.createTicketWithInitialMessage(
                new TicketCreationService.TicketCreationRequest(title, status, company, entitlement, category,
                        requester, initialMessage, parseCreatedAt(row.createdAt()), row.externalIssueLink(), true));
        TicketImportRecord record = record(batch, row, sourceSystem, sourceKey, TicketImportRecord.RESULT_CREATED,
                ticket, null);
        return toResult(record);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    TicketImportResult recordRowFailure(Long batchId, TicketImportRow row, String sourceSystem, String sourceKey,
            RuntimeException ex) {
        TicketImportBatch batch = TicketImportBatch.findById(batchId);
        TicketImportRecord record = record(batch, row, sourceSystem, sourceKey, TicketImportRecord.RESULT_FAILED, null,
                cleanError(ex));
        return toResult(record);
    }

    private String sourceIdentity(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    private TicketImportRecord record(TicketImportBatch batch, TicketImportRow row, String sourceSystem,
            String sourceKey, String result, Ticket ticket, String errorMessage) {
        TicketImportRecord record = new TicketImportRecord();
        record.batch = batch;
        record.sourceSystem = sourceSystem;
        record.sourceKey = sourceKey;
        record.ticket = ticket;
        record.rowNumber = row.rowNumber();
        record.result = result;
        record.errorMessage = errorMessage;
        record.persist();
        return record;
    }

    private TicketImportResult toResult(TicketImportRecord record) {
        return new TicketImportResult(record.rowNumber, record.sourceSystem, record.sourceKey, record.result,
                record.ticket == null ? null : record.ticket.id, record.ticket == null ? null : record.ticket.name,
                record.errorMessage);
    }

    private Company requireCompany(Long companyId) {
        if (companyId == null) {
            throw new BadRequestException("Company is required");
        }
        Company company = Company.findById(companyId);
        if (company == null) {
            throw new BadRequestException("Company not found: " + companyId);
        }
        return company;
    }

    private CompanyEntitlement requireEntitlement(Company company, Long companyEntitlementId) {
        if (companyEntitlementId == null) {
            throw new BadRequestException("Entitlement is required");
        }
        CompanyEntitlement entitlement = CompanyEntitlement.findById(companyEntitlementId);
        if (entitlement == null || entitlement.company == null || !company.id.equals(entitlement.company.id)) {
            throw new BadRequestException("Entitlement not found for company: " + companyEntitlementId);
        }
        return entitlement;
    }

    private ZoneId parseTimezone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timezone.trim());
        } catch (DateTimeException ex) {
            throw new BadRequestException("Timezone is invalid: " + timezone.trim());
        }
    }

    private Company resolveCompany(String name) {
        String normalized = normalizeRequired(name, "Company is required");
        Company company = Company.find("lower(name) = ?1", normalized.toLowerCase(Locale.ENGLISH)).firstResult();
        if (company == null) {
            throw new IllegalArgumentException("Company not found: " + normalized);
        }
        return company;
    }

    private CompanyEntitlement resolveEntitlement(Company company, String name) {
        String normalized = normalizeRequired(name, "Entitlement is required");
        CompanyEntitlement entitlement = CompanyEntitlement.find(
                "select ce from CompanyEntitlement ce join ce.entitlement e where ce.company = ?1 and lower(e.name) = ?2",
                company, normalized.toLowerCase(Locale.ENGLISH)).firstResult();
        if (entitlement == null) {
            throw new IllegalArgumentException("Entitlement not found for company: " + normalized);
        }
        return entitlement;
    }

    private Category resolveCategory(String name) {
        if (name == null || name.isBlank()) {
            return Category.findDefault();
        }
        Category category = Category.find("lower(name) = ?1", name.trim().toLowerCase(Locale.ENGLISH)).firstResult();
        if (category == null) {
            throw new IllegalArgumentException("Category not found: " + name.trim());
        }
        return category;
    }

    private User resolveRequester(String email, User actor) {
        if (email == null || email.isBlank()) {
            return actor;
        }
        User requester = User.find("lower(email) = ?1", email.trim().toLowerCase(Locale.ENGLISH)).firstResult();
        if (requester == null) {
            throw new IllegalArgumentException("Requester not found: " + email.trim());
        }
        return requester;
    }

    private LocalDateTime parseCreatedAt(String value) {
        if (value == null || value.isBlank()) {
            return LocalDateTime.now();
        }
        String trimmed = value.trim();
        try {
            return LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(trimmed).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Created at is invalid: " + trimmed);
            }
        }
    }

    private String normalizeRequired(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private String cleanError(RuntimeException ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return "Unable to import row";
        }
        return message;
    }

    @RegisterForReflection
    public record TicketImportSummary(Long batchId, String sourceType, String fileName, String status, int rowCount,
            int createdCount, int skippedCount, int failedCount, List<TicketImportResult> results) {
    }

    @RegisterForReflection
    public record TicketImportResult(int rowNumber, String sourceSystem, String sourceKey, String result, Long ticketId,
            String ticketName, String errorMessage) {
    }

    @RegisterForReflection
    private record ImportSelection(Company company, CompanyEntitlement entitlement) {
    }
}
