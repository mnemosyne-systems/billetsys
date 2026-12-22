/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Installation;
import ai.mnemosyne_systems.model.Level;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketStackTrace;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.event.EventConstants;
import ai.mnemosyne_systems.util.AttachmentHelper;
import ai.mnemosyne_systems.util.StackTraceExtractor;
import ai.mnemosyne_systems.util.StackTraceExtractor.ExtractedStackTrace;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@ApplicationScoped
public class TicketGroupingService {

    @Inject
    EventService eventService;

    @Inject
    TicketEmailService ticketEmailService;

    @Inject
    CrossReferenceService crossReferenceService;

    @Inject
    ReportService reportService;

    public List<ExtractedStackTrace> extractStackTraces(String messageBody, List<Attachment> attachments) {
        return StackTraceExtractor.extract(messageBody, attachments);
    }

    public Optional<Ticket> findMatchingTicket(Company company, User requesterRestriction,
            List<ExtractedStackTrace> traces) {
        if (company == null || traces == null || traces.isEmpty()) {
            return Optional.empty();
        }
        List<String> fingerprints = traces.stream().map(ExtractedStackTrace::fingerprint).distinct().toList();
        if (fingerprints.isEmpty()) {
            return Optional.empty();
        }
        Ticket match;
        if (requesterRestriction != null) {
            match = TicketStackTrace.find(
                    "select tst.ticket from TicketStackTrace tst join tst.ticket t "
                            + "where t.company = ?1 and t.requester = ?2 and tst.fingerprint in ?3 "
                            + "and (t.status is null or lower(t.status) <> 'closed') order by t.id asc",
                    company, requesterRestriction, fingerprints).firstResult();
        } else {
            match = TicketStackTrace.find(
                    "select tst.ticket from TicketStackTrace tst join tst.ticket t "
                            + "where t.company = ?1 and tst.fingerprint in ?2 "
                            + "and (t.status is null or lower(t.status) <> 'closed') order by t.id asc",
                    company, fingerprints).firstResult();
        }
        return Optional.ofNullable(match);
    }

    public GroupingOutcome groupIntoExistingTicket(Ticket existingTicket, User actor, String messageBody,
            List<Attachment> attachments, boolean isPublic, LocalDateTime messageDate, Boolean escalateOverride,
            boolean extractCrossReferences, Set<Long> accessibleTicketIds, List<ExtractedStackTrace> traces) {
        if (existingTicket == null) {
            return GroupingOutcome.notGrouped(traces);
        }
        String previousStatus = ticketEmailService.computeEffectiveStatus(existingTicket, existingTicket.status);
        boolean reopened = false;
        if ("Resolved".equalsIgnoreCase(existingTicket.status)) {
            existingTicket.status = existingTicket.supportUsers != null && !existingTicket.supportUsers.isEmpty()
                    ? "Assigned"
                    : "Open";
            existingTicket.resolvedAt = null;
            reopened = true;
        }

        Message message = new Message();
        message.body = messageBody == null ? "" : messageBody.trim();
        message.date = messageDate == null ? LocalDateTime.now() : messageDate;
        message.ticket = existingTicket;
        message.author = actor;
        message.isPublic = isPublic;
        AttachmentHelper.attachToMessage(message, attachments);
        message.persistAndFlush();
        eventService.recordMessageCreated(message);
        if (extractCrossReferences) {
            crossReferenceService.extractAndSaveReferences(message, accessibleTicketIds);
        }
        AttachmentHelper.resolveInlineAttachmentUrls(message, attachments);

        registerStackTraces(existingTicket, message, traces);

        Long companyId = existingTicket.company == null ? null : existingTicket.company.id;
        Long actorId = actor == null ? null : actor.id;
        eventService.record(existingTicket.id, EventConstants.TICKET_GROUPED, companyId, actorId,
                "Grouped matching stack trace");

        boolean shouldEscalate = escalateOverride != null ? escalateOverride : isEscalationEnabled();
        boolean escalated = shouldEscalate && escalateTicket(existingTicket, actor);

        if (reopened) {
            eventService.saveTicketEvent(existingTicket, actor);
            ticketEmailService.notifyStatusChange(existingTicket, previousStatus, actor);
        }
        ticketEmailService.notifyMessageChange(existingTicket, message, actor);
        reportService.invalidateAll();
        return new GroupingOutcome(true, existingTicket, message, escalated, reopened, traces);
    }

    public void registerStackTracesFromMessage(Ticket ticket, Message message, List<Attachment> attachments) {
        List<ExtractedStackTrace> traces = extractStackTraces(message == null ? null : message.body, attachments);
        registerStackTraces(ticket, message, traces);
    }

    public void registerStackTraces(Ticket ticket, Message message, List<ExtractedStackTrace> traces) {
        if (ticket == null || ticket.id == null || traces == null || traces.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (ExtractedStackTrace trace : traces) {
            TicketStackTrace existing = TicketStackTrace
                    .find("ticket = ?1 and fingerprint = ?2", ticket, trace.fingerprint()).firstResult();
            if (existing != null) {
                existing.occurrenceCount = existing.occurrenceCount + 1;
                existing.lastSeenAt = now;
                if (message != null && message.id != null) {
                    existing.messageId = message.id;
                }
            } else {
                TicketStackTrace entry = new TicketStackTrace();
                entry.ticket = ticket;
                entry.messageId = message == null ? null : message.id;
                entry.fingerprint = trace.fingerprint();
                entry.stackTrace = trace.stackTrace();
                entry.occurrenceCount = 1;
                entry.createdAt = now;
                entry.lastSeenAt = now;
                entry.persist();
            }
        }
    }

    public boolean isEscalationEnabled() {
        Installation installation = Installation.find("singletonKey", "installation").firstResult();
        return installation != null && Boolean.TRUE.equals(installation.ticketGroupingEscalate);
    }

    public boolean escalateTicket(Ticket ticket, User actor) {
        if (ticket == null || ticket.company == null || ticket.companyEntitlement == null
                || ticket.companyEntitlement.entitlement == null || ticket.companyEntitlement.supportLevel == null) {
            return false;
        }
        CompanyEntitlement currentEntitlement = ticket.companyEntitlement;
        Level currentLevel = currentEntitlement.supportLevel;
        List<CompanyEntitlement> candidates = CompanyEntitlement.find(
                "select ce from CompanyEntitlement ce join fetch ce.supportLevel "
                        + "where ce.company = ?1 and ce.entitlement = ?2",
                ticket.company, currentEntitlement.entitlement).list();
        CompanyEntitlement nextEntitlement = findNextHigherEntitlement(candidates, currentEntitlement, currentLevel);
        if (nextEntitlement == null || nextEntitlement.id.equals(currentEntitlement.id)) {
            return false;
        }
        ticket.companyEntitlement = nextEntitlement;
        String levelName = nextEntitlement.supportLevel == null || nextEntitlement.supportLevel.name == null
                ? "higher level"
                : nextEntitlement.supportLevel.name;
        eventService.record(ticket.id, EventConstants.TICKET_ESCALATED, ticket.company.id,
                actor == null ? null : actor.id, "Escalated to " + levelName);
        reportService.invalidateAll();
        return true;
    }

    private CompanyEntitlement findNextHigherEntitlement(List<CompanyEntitlement> candidates,
            CompanyEntitlement currentEntitlement, Level currentLevel) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        List<CompanyEntitlement> active = candidates.stream().filter(ce -> ce != null && ce.id != null
                && !ce.id.equals(currentEntitlement.id) && ce.supportLevel != null && !isExpired(ce)).toList();
        if (active.isEmpty()) {
            return null;
        }
        if (currentLevel.level != null) {
            Optional<CompanyEntitlement> numericNext = active.stream()
                    .filter(ce -> ce.supportLevel.level != null && ce.supportLevel.level < currentLevel.level)
                    .max(Comparator.comparingInt((CompanyEntitlement ce) -> ce.supportLevel.level)
                            .thenComparing(ce -> ce.id, Comparator.reverseOrder()));
            if (numericNext.isPresent()) {
                return numericNext.get();
            }
        }
        String currentName = currentLevel.name == null ? "" : currentLevel.name.trim().toLowerCase(Locale.ROOT);
        if (!"escalate".equals(currentName) && !"critical".equals(currentName)) {
            Optional<CompanyEntitlement> escalateNamed = active.stream()
                    .filter(ce -> "escalate".equalsIgnoreCase(trimOrNull(ce.supportLevel.name))).findFirst();
            if (escalateNamed.isPresent()) {
                return escalateNamed.get();
            }
        }
        if (!"critical".equals(currentName)) {
            return active.stream().filter(ce -> "critical".equalsIgnoreCase(trimOrNull(ce.supportLevel.name)))
                    .findFirst().orElse(null);
        }
        return null;
    }

    private boolean isExpired(CompanyEntitlement entitlement) {
        if (entitlement == null || entitlement.date == null || entitlement.duration == null) {
            return false;
        }
        LocalDate endDate = entitlement.date;
        if (entitlement.duration == CompanyEntitlement.DURATION_MONTHLY) {
            endDate = endDate.plusMonths(1);
        } else if (entitlement.duration == CompanyEntitlement.DURATION_YEARLY) {
            endDate = endDate.plusYears(1);
        } else {
            return false;
        }
        return LocalDate.now().isAfter(endDate);
    }

    private String trimOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    @RegisterForReflection
    public record GroupingOutcome(boolean grouped, Ticket ticket, Message message, boolean escalated, boolean reopened,
            List<ExtractedStackTrace> traces) {

        static GroupingOutcome notGrouped(List<ExtractedStackTrace> traces) {
            return new GroupingOutcome(false, null, null, false, false, traces == null ? List.of() : traces);
        }
    }
}
