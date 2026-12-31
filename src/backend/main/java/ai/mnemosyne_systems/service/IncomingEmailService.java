/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.resource.MessageVisibilitySupport;
import ai.mnemosyne_systems.util.AttachmentHelper;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.StackTraceExtractor.ExtractedStackTrace;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jboss.logging.Logger;

@ApplicationScoped
public class IncomingEmailService {

    private static final Logger LOGGER = Logger.getLogger(IncomingEmailService.class);
    private static final Pattern SUBJECT_TICKET_PATTERN = Pattern.compile("\\[([^\\]]+)]");

    @Inject
    TicketEmailService ticketEmailService;

    @Inject
    EventService eventService;

    @Inject
    TicketGroupingService ticketGroupingService;

    @Transactional
    public IncomingEmailResult processIncomingEmail(String from, String subject, String body,
            List<Attachment> attachments) {
        if (body == null || body.isBlank()) {
            throw new BadRequestException("Body is required");
        }
        String fromAddress = from == null ? "" : from.trim().toLowerCase();
        if (fromAddress.isBlank()) {
            LOGGER.warn("Ignoring incoming email: missing From");
            return IncomingEmailResult.ignored();
        }
        User sender = User.find("email", fromAddress).firstResult();
        if (sender == null) {
            LOGGER.warnf("Ignoring incoming email: user not found for From '%s'", fromAddress);
            return IncomingEmailResult.ignored();
        }
        if (!sender.active) {
            LOGGER.warnf("Ignoring incoming email: user '%s' is inactive", fromAddress);
            return IncomingEmailResult.ignored();
        }
        String ticketName = extractTicketName(subject);
        Ticket ticket = resolveTicket(ticketName);
        if (ticketName != null) {
            if (ticket == null) {
                LOGGER.warnf("Ignoring incoming email: ticket '%s' not found for From '%s'", ticketName, fromAddress);
                return IncomingEmailResult.ignored();
            }
            if (!senderMatchesTicket(sender, ticket)) {
                LOGGER.warnf("Ignoring incoming email: From '%s' does not match ticket '%s'", fromAddress, ticket.name);
                return IncomingEmailResult.ignored();
            }
        }
        List<ExtractedStackTrace> traces = ticketGroupingService.extractStackTraces(body, attachments);
        if (ticket == null) {
            Company company = companyForSender(sender);
            if (company == null) {
                LOGGER.warnf("Ignoring incoming email: no company found for From '%s'", sender.email);
                return IncomingEmailResult.ignored();
            }
            User requesterRestriction = (AuthHelper.isTam(sender) || AuthHelper.isSuperuser(sender)
                    || AuthHelper.isSupport(sender)) ? null : sender;
            Ticket matched = ticketGroupingService.findMatchingTicket(company, requesterRestriction, traces)
                    .orElse(null);
            if (matched != null) {
                ticketGroupingService.groupIntoExistingTicket(matched, sender, body, attachments, true, null, null,
                        false, null, traces);
                return IncomingEmailResult.processed(matched.name);
            }
            ticket = createTicketForIncoming(company, sender, subject, body);
        }
        Message message = new Message();
        message.body = body.trim();
        message.date = LocalDateTime.now();
        message.ticket = ticket;
        message.author = sender;
        AttachmentHelper.attachToMessage(message, attachments);
        message.persistAndFlush();
        eventService.recordMessageCreated(message);
        ticketGroupingService.registerStackTraces(ticket, message, traces);
        AttachmentHelper.resolveInlineAttachmentUrls(message, attachments);
        ticketEmailService.notifyMessageChange(ticket, message, sender);
        return IncomingEmailResult.processed(ticket.name);
    }

    private Ticket resolveTicket(String ticketName) {
        if (ticketName == null) {
            return null;
        }
        return Ticket.find("name = ?1 order by id desc", ticketName).firstResult();
    }

    private String extractTicketName(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        Matcher matcher = SUBJECT_TICKET_PATTERN.matcher(subject);
        if (!matcher.find()) {
            return null;
        }
        String candidate = matcher.group(1);
        return candidate == null ? null : candidate.trim();
    }

    private Ticket createTicketForIncoming(Company company, User sender, String subject, String body) {
        CompanyEntitlement entitlement = CompanyEntitlement.find(
                "select ce from CompanyEntitlement ce join fetch ce.entitlement join fetch ce.supportLevel where ce.company = ?1 order by ce.entitlement.name, ce.supportLevel.level, ce.supportLevel.id",
                company).firstResult();
        if (entitlement == null) {
            throw new BadRequestException("Entitlement is required to create ticket from email");
        }
        Ticket ticket = new Ticket();
        ticket.name = Ticket.nextName(company);
        ticket.title = incomingTitle(subject, body, ticket.name);
        ticket.status = "Open";
        ticket.company = company;
        ticket.requester = sender;
        ticket.companyEntitlement = entitlement;
        ticket.category = Category.findDefault();
        ticket.persist();
        eventService.saveTicketEvent(ticket, sender);
        assignCompanyTams(ticket);
        return ticket;
    }

    private String incomingTitle(String subject, String body, String fallback) {
        String title = Ticket.normalizeTitle(subject);
        if (title != null) {
            return title;
        }
        if (body != null) {
            for (String line : body.split("\\R")) {
                title = Ticket.normalizeTitle(line);
                if (title != null) {
                    return title;
                }
            }
        }
        return fallback;
    }

    private Company companyForSender(User sender) {
        if (sender == null) {
            return null;
        }
        return Company.find("select c from Company c join c.users u where u = ?1 order by c.id", sender).firstResult();
    }

    private boolean senderMatchesTicket(User sender, Ticket ticket) {
        if (sender == null || sender.id == null || !sender.active || ticket == null) {
            return false;
        }
        if (MessageVisibilitySupport.canAccessTicket(sender, ticket)) {
            return true;
        }
        return containsUser(ticket.userUsers, sender) || containsUser(ticket.externalUsers, sender)
                || containsUser(ticket.tamUsers, sender) || containsUser(ticket.supportUsers, sender);
    }

    private boolean containsUser(List<User> users, User sender) {
        if (users == null || sender == null || sender.id == null) {
            return false;
        }
        for (User user : users) {
            if (user != null && user.id != null && sender.id.equals(user.id)) {
                return true;
            }
        }
        return false;
    }

    private void assignCompanyTams(Ticket ticket) {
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

    @RegisterForReflection
    public record IncomingEmailResult(boolean processed, String ticketName) {

        static IncomingEmailResult processed(String ticketName) {
            return new IncomingEmailResult(true, ticketName);
        }

        static IncomingEmailResult ignored() {
            return new IncomingEmailResult(false, null);
        }
    }
}
