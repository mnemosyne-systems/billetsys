/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.util.MessageAudienceSupport;
import ai.mnemosyne_systems.util.TicketStatusSupport;
import io.quarkus.mailer.Mail;
import io.quarkus.qute.RawString;
import io.quarkus.mailer.Mailer;
import io.quarkus.qute.Location;
import io.quarkus.qute.Template;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@ApplicationScoped
public class TicketEmailService {

    @Inject
    Mailer mailer;

    @Inject
    MarkdownService markdownService;

    @Location("mail/ticket-change-subject.txt")
    Template subjectTemplate;

    @Location("mail/ticket-change-body.txt")
    Template bodyTextTemplate;

    @Location("mail/ticket-change-body.html")
    Template bodyHtmlTemplate;

    @Location("mail/ticket-escalation-subject.txt")
    Template escalationSubjectTemplate;

    @Location("mail/ticket-escalation-body.txt")
    Template escalationTextTemplate;

    @Location("mail/ticket-escalation-body.html")
    Template escalationHtmlTemplate;

    @ConfigProperty(name = "ticket.mailer.from")
    String fromAddress;

    public void notifyMessageChange(Ticket ticket, Message message, User actor) {
        send(ticket, message, actor, "Message", null);
    }

    public void notifyStatusChange(Ticket ticket, String previousStatus, User actor) {
        send(ticket, null, actor, "Status", normalize(previousStatus));
    }

    /** Tells the support person who got the ticket through a tier change. */
    public void notifyTierChange(Ticket ticket, User assignee, boolean escalated, User actor) {
        if (assignee.email == null || assignee.email.isBlank()) {
            return;
        }
        String headline = (escalated ? "Escalated to tier " : "De-escalated to tier ") + ticket.currentSupportTier();
        mailer.send(createMail(assignee, escalationSubject(ticket, headline),
                renderEscalation(escalationTextTemplate, ticket, headline, null, actor),
                renderEscalation(escalationHtmlTemplate, ticket, headline, null, actor)));
    }

    public void notifyEngineering(Ticket ticket, String email, User actor) {
        String headline = "Escalated to Engineering";
        Message first = Message.find("ticket = ?1 order by date, id", ticket).firstResult();
        String description = first == null ? null : first.body;
        mailer.send(Mail
                .withText(email.trim(), escalationSubject(ticket, headline),
                        renderEscalation(escalationTextTemplate, ticket, headline, description, actor))
                .setFrom(fromAddress)
                .setHtml(renderEscalation(escalationHtmlTemplate, ticket, headline, description, actor)));
    }

    private String escalationSubject(Ticket ticket, String headline) {
        return escalationSubjectTemplate.data("ticket", ticket).data("headline", headline).render().strip();
    }

    private String renderEscalation(Template template, Ticket ticket, String headline, String description, User actor) {
        String level = ticket.companyEntitlement == null || ticket.companyEntitlement.supportLevel == null ? null
                : ticket.companyEntitlement.supportLevel.name;
        return template.data("ticket", ticket).data("headline", headline).data("title", ticket.displayTitle())
                .data("company", ticket.company == null ? "-" : ticket.company.name)
                .data("category", ticket.category == null ? "-" : ticket.category.name).data("level", normalize(level))
                .data("actorName", actor == null ? "System" : actor.name).data("description", description)
                .data("descriptionHtml",
                        new RawString(description == null ? "" : markdownService.renderHtml(description)))
                .render();
    }

    private void send(Ticket ticket, Message message, User actor, String eventType, String previousStatus) {
        if (ticket == null || ticket.id == null) {
            return;
        }
        List<User> recipientUsers = recipientUsers(ticket, message);
        if (recipientUsers.isEmpty()) {
            return;
        }
        String actorName = actor == null ? "System" : actor.name;
        String currentStatus = computeEffectiveStatus(ticket, ticket.status);
        String customerPrevious = TicketStatusSupport.forCustomer(previousStatus);
        String customerCurrent = TicketStatusSupport.forCustomer(currentStatus);
        boolean customerSeesChange = !"Status".equals(eventType) || !customerCurrent.equalsIgnoreCase(customerPrevious);
        String subject = subjectTemplate.data("ticket", ticket).data("eventType", eventType).render().strip();
        String staffText = renderText(ticket, message, eventType, previousStatus, currentStatus, actorName);
        String staffHtml = renderHtml(ticket, message, eventType, previousStatus, currentStatus, actorName);
        String customerText = renderText(ticket, message, eventType, customerPrevious, customerCurrent, actorName);
        String customerHtml = renderHtml(ticket, message, eventType, customerPrevious, customerCurrent, actorName);
        for (User recipient : recipientUsers) {
            boolean staff = TicketStatusSupport.seesInternalStatus(recipient);
            if (!staff && !customerSeesChange) {
                continue;
            }
            Mail mail = createMail(recipient, subject, staff ? staffText : customerText,
                    staff ? staffHtml : customerHtml);
            addAttachments(mail, message);
            mailer.send(mail);
        }
    }

    private List<User> recipientUsers(Ticket ticket, Message message) {
        Set<Long> seen = new LinkedHashSet<>();
        List<User> result = new ArrayList<>();
        MessageAudienceSupport.Audience audience = messageAudience(message);
        addUser(seen, result, ticket.requester, audience);
        if (ticket.tamUsers != null) {
            for (User user : ticket.tamUsers) {
                addUser(seen, result, user, audience);
            }
        }
        if (ticket.supportUsers != null) {
            for (User user : ticket.supportUsers) {
                addUser(seen, result, user, audience);
            }
        }
        if (ticket.userUsers != null) {
            for (User user : ticket.userUsers) {
                addUser(seen, result, user, audience);
            }
        }
        if (ticket.externalUsers != null) {
            for (User user : ticket.externalUsers) {
                addUser(seen, result, user, audience);
            }
        }
        if (audience == MessageAudienceSupport.Audience.USER_SUPERUSER && ticket.company != null
                && ticket.company.users != null) {
            for (User user : ticket.company.users) {
                addUser(seen, result, user, audience);
            }
        }
        return result;
    }

    private void addUser(Set<Long> seen, List<User> result, User user, MessageAudienceSupport.Audience audience) {
        if (user == null || user.id == null || user.email == null || user.email.isBlank()) {
            return;
        }
        if (audience != null && !MessageAudienceSupport.belongsToAudience(user, audience)) {
            return;
        }
        if (seen.add(user.id)) {
            result.add(user);
        }
    }

    private MessageAudienceSupport.Audience messageAudience(Message message) {
        if (message == null || message.isPublic) {
            return null;
        }
        return MessageAudienceSupport.audienceFor(message.author);
    }

    private String renderText(Ticket ticket, Message message, String eventType, String previousStatus,
            String currentStatus, String actorName) {
        return bodyTextTemplate.data("ticket", ticket).data("message", message).data("eventType", eventType)
                .data("previousStatus", previousStatus).data("currentStatus", currentStatus)
                .data("actorName", actorName).render();
    }

    private String renderHtml(Ticket ticket, Message message, String eventType, String previousStatus,
            String currentStatus, String actorName) {
        return bodyHtmlTemplate.data("ticket", ticket).data("message", message).data("eventType", eventType)
                .data("previousStatus", previousStatus).data("currentStatus", currentStatus)
                .data("actorName", actorName)
                .data("messageHtml",
                        message == null ? new RawString("") : new RawString(markdownService.renderHtml(message.body)))
                .render();
    }

    private Mail createMail(User recipient, String subject, String text, String html) {
        String recipientEmail = recipient.email.trim().toLowerCase();
        if ("text".equalsIgnoreCase(recipient.emailFormat)) {
            return Mail.withText(recipientEmail, subject, text).setFrom(fromAddress);
        }
        if ("html".equalsIgnoreCase(recipient.emailFormat)) {
            return Mail.withHtml(recipientEmail, subject, html).setFrom(fromAddress);
        }
        return Mail.withText(recipientEmail, subject, text).setFrom(fromAddress).setHtml(html);
    }

    private void addAttachments(Mail mail, Message message) {
        if (message == null || message.attachments == null) {
            return;
        }
        for (Attachment attachment : message.attachments) {
            if (attachment != null && attachment.name != null && attachment.data != null) {
                mail.addAttachment(attachment.name, attachment.data,
                        attachment.mimeType == null || attachment.mimeType.isBlank() ? "application/octet-stream"
                                : attachment.mimeType);
            }
        }
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value.trim();
    }

    public String computeEffectiveStatus(Ticket ticket, String status) {
        String normalized = status == null || status.isBlank() ? "Open" : status.trim();
        if ("Open".equalsIgnoreCase(normalized) && ticket != null && ticket.supportUsers != null
                && !ticket.supportUsers.isEmpty()) {
            return "Assigned";
        }
        return normalized;
    }
}
