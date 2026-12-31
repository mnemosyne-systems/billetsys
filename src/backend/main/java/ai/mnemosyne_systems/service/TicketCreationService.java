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
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.util.StackTraceExtractor.ExtractedStackTrace;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@ApplicationScoped
public class TicketCreationService {

    @Inject
    EventService eventService;

    @Inject
    TicketBootstrapService ticketBootstrapService;

    @Inject
    TicketGroupingService ticketGroupingService;

    public Ticket createTicketWithInitialMessage(TicketCreationRequest request) {
        List<ExtractedStackTrace> traces = ticketGroupingService.extractStackTraces(request.initialMessage(),
                List.of());
        Ticket matched = ticketGroupingService.findMatchingTicket(request.company(), null, traces).orElse(null);
        if (matched != null) {
            ticketGroupingService.groupIntoExistingTicket(matched, request.requester(), request.initialMessage(),
                    List.of(), request.initialMessagePublic(), request.messageDate(), null, false, null, traces);
            return matched;
        }
        Ticket ticket = new Ticket();
        ticket.name = Ticket.nextName(request.company());
        ticket.title = Ticket.normalizeTitle(request.title());
        ticket.status = request.status();
        ticket.company = request.company();
        ticket.requester = request.requester();
        ticket.companyEntitlement = request.companyEntitlement();
        ticket.affectsVersion = defaultAffectsVersion(request.companyEntitlement());
        ticket.category = request.category() == null ? Category.findDefault() : request.category();
        ticket.externalIssueLink = trimOrNull(request.externalIssueLink());
        ticket.persist();
        eventService.saveTicketEvent(ticket, request.requester());
        assignCompanyTams(ticket);

        Message message = new Message();
        message.body = request.initialMessage();
        message.date = request.messageDate() == null ? LocalDateTime.now() : request.messageDate();
        message.ticket = ticket;
        message.author = request.requester();
        message.isPublic = request.initialMessagePublic();
        message.persist();
        // Identity ids are assigned on persist.
        eventService.recordMessageCreated(message);
        ticketGroupingService.registerStackTraces(ticket, message, traces);
        return ticket;
    }

    public void assignCompanyTams(Ticket ticket) {
        if (ticket == null || ticket.company == null) {
            return;
        }
        List<User> tams = User
                .find("select u from Company c join c.users u where c = ?1 and lower(u.type) = ?2 and u.active = true",
                        ticket.company, User.TYPE_TAM)
                .list();
        if (tams.isEmpty()) {
            return;
        }
        ticket.tamUsers.size();
        Set<Long> existingIds = new HashSet<>();
        for (User existing : ticket.tamUsers) {
            if (existing.id != null) {
                existingIds.add(existing.id);
            }
        }
        for (User tam : tams) {
            if (tam.id != null && !existingIds.contains(tam.id)) {
                ticket.tamUsers.add(tam);
            }
        }
    }

    public Version defaultAffectsVersion(CompanyEntitlement companyEntitlement) {
        return ticketBootstrapService.defaultAffectsVersion(companyEntitlement);
    }

    private String trimOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    @RegisterForReflection
    public record TicketCreationRequest(String title, String status, Company company,
            CompanyEntitlement companyEntitlement, Category category, User requester, String initialMessage,
            LocalDateTime messageDate, String externalIssueLink, boolean initialMessagePublic) {
    }
}
