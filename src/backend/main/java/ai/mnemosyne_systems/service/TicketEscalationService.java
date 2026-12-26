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
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.UserAvailability;
import ai.mnemosyne_systems.model.event.EventConstants;
import io.quarkus.hibernate.orm.panache.Panache;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Moves tickets between support tiers and hands them to a person who has the new tier. */
@ApplicationScoped
public class TicketEscalationService {

    /** How many more open tickets a person with expertise may have than the least busy one and still be picked. */
    static final int EXPERTISE_LOAD_MARGIN = 2;

    @Inject
    EventService eventService;

    @Inject
    TicketEmailService ticketEmailService;

    /** Serializes tier changes of a ticket. Call it before the ticket is loaded. */
    public void lock(Long ticketId) {
        Panache.getEntityManager().createNativeQuery("select id from tickets where id = ?1 for update")
                .setParameter(1, ticketId).getResultList();
    }

    public void escalate(Ticket ticket, User actor, boolean automatic) {
        requireActive(ticket);
        int tier = ticket.currentSupportTier();
        if (tier < User.MAX_SUPPORT_TIER) {
            changeTier(ticket, tier + 1, actor, automatic);
            return;
        }
        if (isEngineeringNotified(ticket)) {
            throw new EscalationException("Engineering is already notified");
        }
        Installation installation = Installation.find("singletonKey", "installation").firstResult();
        String email = installation == null ? null : installation.engineeringEmail;
        if (email == null || email.isBlank()) {
            throw new EscalationException("No Engineering email is configured");
        }
        User holder = currentHolder(ticket, tier);
        record(ticket, TicketEscalation.ENGINEERING, holder, holder, actor, automatic);
        eventService.recordTicketEvent(ticket, actor, EventConstants.TICKET_ENGINEERING_NOTIFIED,
                "Engineering notified");
        ticketEmailService.notifyEngineering(ticket, email, actor);
    }

    public void deescalate(Ticket ticket, User actor) {
        requireActive(ticket);
        int tier = ticket.currentSupportTier();
        if (tier <= User.MIN_SUPPORT_TIER) {
            throw new EscalationException("Ticket is already at tier " + User.MIN_SUPPORT_TIER);
        }
        changeTier(ticket, tier - 1, actor, false);
    }

    public boolean isEngineeringNotified(Ticket ticket) {
        TicketEscalation latest = latest(ticket);
        return latest != null && latest.toTier == TicketEscalation.ENGINEERING;
    }

    public TicketEscalation latest(Ticket ticket) {
        return TicketEscalation.find("ticket = ?1 order by id desc", ticket).firstResult();
    }

    public static boolean isActive(Ticket ticket) {
        return !"Resolved".equalsIgnoreCase(ticket.status) && !"Closed".equalsIgnoreCase(ticket.status);
    }

    private void requireActive(Ticket ticket) {
        if (!isActive(ticket)) {
            throw new EscalationException("Ticket is " + ticket.status.toLowerCase());
        }
    }

    private void changeTier(Ticket ticket, int target, User actor, boolean automatic) {
        int previousTier = ticket.currentSupportTier();
        boolean up = target > previousTier;
        String previousStatus = ticketEmailService.computeEffectiveStatus(ticket, ticket.status);
        User from = currentHolder(ticket, previousTier);
        User to = currentHolder(ticket, target);
        if (to == null) {
            to = pickSupport(ticket, target, actor, up);
        }
        if (to == null) {
            throw new EscalationException("No support person has tier " + target);
        }

        for (User member : List.copyOf(ticket.supportUsers)) {
            if (!member.hasSupportTier(target)) {
                ticket.supportUsers.remove(member);
                eventService.recordTicketUserAssociation(ticket, actor, member,
                        EventConstants.TICKET_SUPPORT_USER_REMOVED);
            }
        }
        Long assigneeId = to.id;
        boolean added = ticket.supportUsers.stream().noneMatch(member -> member.id.equals(assigneeId));
        if (added) {
            ticket.supportUsers.add(to);
            eventService.recordTicketUserAssociation(ticket, actor, to, EventConstants.TICKET_SUPPORT_USER_ADDED);
        }

        record(ticket, target, from, to, actor, automatic);
        ticket.supportTier = target;
        eventService.recordTicketEvent(ticket, actor,
                up ? EventConstants.TICKET_TIER_ESCALATED : EventConstants.TICKET_TIER_DEESCALATED,
                (up ? "Escalated to tier " : "De-escalated to tier ") + target);

        if (ticket.status == null || ticket.status.isBlank() || "Open".equalsIgnoreCase(ticket.status)) {
            ticket.status = "Assigned";
            if (!"Assigned".equalsIgnoreCase(previousStatus)) {
                ticketEmailService.notifyStatusChange(ticket, previousStatus, actor);
            }
        }
        eventService.saveTicketEvent(ticket, actor);
        if (added && !isSame(to, actor)) {
            ticketEmailService.notifyTierChange(ticket, to, up, actor);
        }
    }

    /** The person on the ticket who works at the tier; the latest user id wins, as in the ticket list. */
    private User currentHolder(Ticket ticket, int tier) {
        return ticket.supportUsers.stream().filter(user -> user.active && user.hasSupportTier(tier))
                .max(Comparator.comparing((User user) -> user.id)).orElse(null);
    }

    private User pickSupport(Ticket ticket, int tier, User actor, boolean up) {
        List<User> candidates = User.<User> list("active = true and lower(type) = ?1 order by id", User.TYPE_SUPPORT)
                .stream().filter(user -> user.hasSupportTier(tier)).toList();
        if (candidates.isEmpty()) {
            return null;
        }
        // Somebody away is only picked when everybody is away.
        Set<Long> away = awayToday();
        List<User> available = candidates.stream().filter(user -> !away.contains(user.id)).toList();
        List<User> pool = available.isEmpty() ? candidates : available;

        if (!up) {
            User previous = escalatedBy(ticket, tier, pool);
            if (previous != null) {
                return previous;
            }
        }
        if (ticket.supportUsers.isEmpty()) {
            User self = pool.stream().filter(user -> isSame(user, actor)).findFirst().orElse(null);
            if (self != null) {
                return self;
            }
        }

        Map<Long, Long> load = countTickets("select u.id, count(t) from Ticket t join t.supportUsers u "
                + "where t.status is null or lower(t.status) not in ('resolved', 'closed') group by u.id");
        Map<Long, Long> expertise = ticket.category == null ? Map.of()
                : countTickets("select u.id, count(t) from Ticket t join t.supportUsers u "
                        + "where lower(t.status) in ('resolved', 'closed') and t.category.id = ?1 group by u.id",
                        ticket.category.id);
        long lowest = pool.stream().mapToLong(user -> load.getOrDefault(user.id, 0L)).min().orElse(0L);
        return pool.stream().filter(user -> load.getOrDefault(user.id, 0L) <= lowest + EXPERTISE_LOAD_MARGIN)
                .min(Comparator.comparingLong((User user) -> -expertise.getOrDefault(user.id, 0L))
                        .thenComparingLong(user -> load.getOrDefault(user.id, 0L)).thenComparing(user -> user.id))
                .orElse(null);
    }

    /** The person who had the ticket when it last left the tier. */
    private User escalatedBy(Ticket ticket, int tier, List<User> pool) {
        TicketEscalation escalation = TicketEscalation
                .find("ticket = ?1 and fromTier = ?2 and toTier = ?3 order by id desc", ticket, tier, tier + 1)
                .firstResult();
        if (escalation == null || escalation.fromUserId == null) {
            return null;
        }
        return pool.stream().filter(user -> user.id.equals(escalation.fromUserId)).findFirst().orElse(null);
    }

    private Set<Long> awayToday() {
        List<UserAvailability> entries = UserAvailability.list("scope = ?1 and startDate <= ?2 and endDate >= ?2",
                UserAvailability.SCOPE_PERSONAL, LocalDate.now());
        Set<Long> ids = new HashSet<>();
        for (UserAvailability entry : entries) {
            if (entry.user != null) {
                ids.add(entry.user.id);
            }
        }
        return ids;
    }

    private Map<Long, Long> countTickets(String query, Object... parameters) {
        var typed = Panache.getEntityManager().createQuery(query, Object[].class);
        for (int i = 0; i < parameters.length; i++) {
            typed.setParameter(i + 1, parameters[i]);
        }
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : typed.getResultList()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private void record(Ticket ticket, int target, User from, User to, User actor, boolean automatic) {
        TicketEscalation escalation = new TicketEscalation();
        escalation.ticket = ticket;
        escalation.fromTier = ticket.currentSupportTier();
        escalation.toTier = target;
        escalation.fromUserId = from == null ? null : from.id;
        escalation.toUserId = to == null ? null : to.id;
        escalation.actorId = actor == null ? null : actor.id;
        escalation.automatic = automatic;
        escalation.createdAt = LocalDateTime.now();
        escalation.persist();
    }

    private static boolean isSame(User left, User right) {
        return left != null && right != null && left.id != null && left.id.equals(right.id);
    }

    /** The tier change is not possible; the message is shown to the user. */
    public static class EscalationException extends RuntimeException {
        public EscalationException(String message) {
            super(message);
        }
    }
}
