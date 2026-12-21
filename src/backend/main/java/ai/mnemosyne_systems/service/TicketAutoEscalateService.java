/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.service;

import ai.mnemosyne_systems.model.Installation;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.TicketEscalation;
import ai.mnemosyne_systems.model.event.EventConstants;
import ai.mnemosyne_systems.service.TicketEscalationService.EscalationException;
import io.quarkus.hibernate.orm.panache.Panache;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.List;
import org.jboss.logging.Logger;

@ApplicationScoped
public class TicketAutoEscalateService {

    public static final int DEFAULT_AUTO_ESCALATE_HOURS = 24;

    private static final Logger LOGGER = Logger.getLogger(TicketAutoEscalateService.class);

    @Inject
    TicketEscalationService escalationService;

    @Scheduled(cron = "0 */15 * * * ?", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public void autoEscalateTickets() {
        LocalDateTime threshold = QuarkusTransaction.requiringNew().call(this::threshold);
        if (threshold == null) {
            return;
        }
        List<Long> ticketIds = QuarkusTransaction.requiringNew().call(() -> dueTickets(threshold));
        for (Long ticketId : ticketIds) {
            // One transaction per ticket, so a failure does not undo the others.
            try {
                QuarkusTransaction.requiringNew().run(() -> escalate(ticketId, threshold));
            } catch (EscalationException e) {
                LOGGER.debugf("Ticket %d was not escalated: %s", ticketId, e.getMessage());
            } catch (RuntimeException e) {
                LOGGER.errorf(e, "Failed to escalate ticket %d", ticketId);
            }
        }
    }

    /** Tickets that reached their tier before this time are due. Null when nothing can be due. */
    private LocalDateTime threshold() {
        Installation installation = Installation.find("singletonKey", "installation").firstResult();
        if (installation == null || !Boolean.TRUE.equals(installation.autoEscalate)) {
            return null;
        }
        int hours = installation.autoEscalateHours == null ? DEFAULT_AUTO_ESCALATE_HOURS
                : installation.autoEscalateHours;
        LocalDateTime threshold = LocalDateTime.now().minusHours(hours);
        // Time before the setting was enabled does not count, or old tickets would all escalate at once.
        return installation.autoEscalateSince != null && installation.autoEscalateSince.isAfter(threshold) ? null
                : threshold;
    }

    private List<Long> dueTickets(LocalDateTime threshold) {
        return Panache.getEntityManager().createQuery("select t.id from Ticket t "
                + "where (t.status is null or lower(t.status) not in ('resolved', 'closed', 'waiting for external feedback')) "
                + "and (exists (select o from Event o where o.key = t.id and o.eventType = ?1 and o.createdAt <= ?2) "
                + "or exists (select m from Message m where m.ticket = t and m.date <= ?2)) "
                + "and not exists (select e from TicketEscalation e where e.ticket = t and e.createdAt > ?2) "
                + "and not exists (select e from TicketEscalation e where e.ticket = t and e.toTier = ?3 "
                + "and not exists (select n from TicketEscalation n where n.ticket = t and n.id > e.id)) "
                + "order by t.id", Long.class).setParameter(1, EventConstants.TICKET_OPENED).setParameter(2, threshold)
                .setParameter(3, TicketEscalation.ENGINEERING).getResultList();
    }

    private void escalate(Long ticketId, LocalDateTime threshold) {
        escalationService.lock(ticketId);
        Ticket ticket = Ticket.findById(ticketId);
        if (ticket == null) {
            return;
        }
        // Somebody may have moved the ticket since the list was read.
        TicketEscalation latest = escalationService.latest(ticket);
        if (latest == null || !latest.createdAt.isAfter(threshold)) {
            escalationService.escalate(ticket, null, true);
        }
    }
}
