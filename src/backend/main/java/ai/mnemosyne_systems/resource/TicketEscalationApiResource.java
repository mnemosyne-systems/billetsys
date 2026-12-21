/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.service.TicketEscalationService;
import ai.mnemosyne_systems.service.TicketEscalationService.EscalationException;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.CurrentUser;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/ticket-escalations")
@Produces(MediaType.APPLICATION_JSON)
@Blocking
@RolesAllowed({ "support", "tam" })
public class TicketEscalationApiResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketEscalationService escalationService;

    @Inject
    UserResource userResource;

    @GET
    @Path("/{ticketId}")
    @Transactional
    public EscalationResponse get(@PathParam("ticketId") Long ticketId) {
        return toResponse(findTicket(ticketId));
    }

    @POST
    @Path("/{ticketId}/escalate")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Transactional
    public EscalationResponse escalate(@PathParam("ticketId") Long ticketId, @FormParam("tier") Integer tier) {
        return change(ticketId, tier, true);
    }

    @POST
    @Path("/{ticketId}/deescalate")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Transactional
    public EscalationResponse deescalate(@PathParam("ticketId") Long ticketId, @FormParam("tier") Integer tier) {
        return change(ticketId, tier, false);
    }

    private EscalationResponse change(Long ticketId, Integer tier, boolean up) {
        escalationService.lock(ticketId);
        Ticket ticket = findTicket(ticketId);
        // The tier the user saw; a second click or a change by somebody else must not move the ticket again.
        if (tier == null || tier != ticket.currentSupportTier()) {
            throw conflict("The ticket is now at tier " + ticket.currentSupportTier());
        }
        try {
            if (up) {
                escalationService.escalate(ticket, currentUser.get(), false);
            } else {
                escalationService.deescalate(ticket, currentUser.get());
            }
        } catch (EscalationException e) {
            throw conflict(e.getMessage());
        }
        return toResponse(ticket);
    }

    private Ticket findTicket(Long ticketId) {
        User user = currentUser.get();
        Ticket ticket = AuthHelper.isSupport(user) ? Ticket.findById(ticketId)
                : userResource.findTicketForUser(user, ticketId);
        if (ticket == null) {
            throw new NotFoundException();
        }
        return ticket;
    }

    private EscalationResponse toResponse(Ticket ticket) {
        int tier = ticket.currentSupportTier();
        boolean active = TicketEscalationService.isActive(ticket);
        boolean notified = escalationService.isEngineeringNotified(ticket);
        return new EscalationResponse(tier, notified, active && !notified, active && tier > User.MIN_SUPPORT_TIER);
    }

    private static WebApplicationException conflict(String message) {
        return new WebApplicationException(
                Response.status(Response.Status.CONFLICT).type(MediaType.TEXT_PLAIN).entity(message).build());
    }

    public record EscalationResponse(int tier, boolean engineeringNotified, boolean canEscalate,
            boolean canDeescalate) {
    }
}
