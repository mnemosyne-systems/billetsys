/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.service.TicketBootstrapService;
import ai.mnemosyne_systems.service.TicketCustomFieldService;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.CurrentUser;
import io.quarkus.runtime.annotations.RegisterForReflection;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Path("/api/ticket-workbench")
@Produces(MediaType.APPLICATION_JSON)
@Blocking
@RolesAllowed("support")
public class TicketWorkbenchApiResource {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMMM d yyyy, h.mma",
            Locale.ENGLISH);

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketBootstrapService ticketBootstrapService;

    @Inject
    TicketCustomFieldService ticketCustomFieldService;

    @GET
    @Transactional
    public TicketListResponse list() {
        User user = currentUser.get();
        List<Ticket> tickets = Ticket.listAll();
        Map<Long, String> lastMessageLabels = new LinkedHashMap<>();
        for (Message message : MessageVisibilitySupport
                .filterVisibleMessages(Message.<Message> list("order by date desc"), user)) {
            if (message.ticket != null && message.ticket.id != null
                    && !lastMessageLabels.containsKey(message.ticket.id)) {
                lastMessageLabels.put(message.ticket.id, formatDate(message.date));
            }
        }
        return new TicketListResponse("Tickets", "/tickets/new", tickets.stream()
                .map(ticket -> new TicketListItem(ticket.id, ticket.name, ticket.status,
                        ticket.company == null ? null : ticket.company.name,
                        ticket.requester == null ? null : ticket.requester.getDisplayName(),
                        ticket.category == null ? null : ticket.category.name, lastMessageLabels.get(ticket.id),
                        "/support/tickets/" + ticket.id, "/tickets/" + ticket.id + "/edit", ticket.externalIssueLink))
                .toList());
    }

    @GET
    @Path("/bootstrap")
    @Transactional
    public TicketFormResponse bootstrap(@QueryParam("ticketId") Long ticketId,
            @QueryParam("companyId") Long companyId) {
        User user = currentUser.get();
        Ticket ticket = ticketId == null ? new Ticket()
                : Ticket.find(
                        "select t from Ticket t left join fetch t.companyEntitlement ce left join fetch ce.entitlement left join fetch ce.supportLevel where t.id = ?1",
                        ticketId).firstResult();
        if (ticketId != null && ticket == null) {
            throw new NotFoundException();
        }
        Company selectedCompany = determineCompany(ticket, companyId);
        List<TicketBootstrapService.CompanyEntitlementOption> entitlements = selectedCompany == null ? List.of()
                : ticketBootstrapService.entitlementOptionsForCompany(selectedCompany.id);
        Long selectedEntitlementId = determineEntitlementId(ticket, entitlements);
        Long versionsEntitlementId = entitlementIdForVersions(ticket, selectedEntitlementId, entitlements);
        List<TicketBootstrapService.VersionOption> versions = versionsEntitlementId == null ? List.of()
                : ticketBootstrapService.versionOptionsForEntitlement(versionsEntitlementId);
        TicketBootstrapService.VersionOption defaultVersion = TicketBootstrapService
                .selectDefaultVersionOption(versions);
        Category defaultCategory = ticket.category == null ? Category.findDefault() : ticket.category;
        if (ticketId == null) {
            ticket.status = ticket.status == null ? "Open" : ticket.status;
            ticket.title = ticket.displayTitle();
            ticket.company = selectedCompany;
            ticket.category = defaultCategory;
        }
        List<TicketCustomFieldService.CustomFieldView> customFields = ticketId == null
                ? TicketCustomFieldService.toViews(ticketCustomFieldService.activeDefinitions())
                : ticketCustomFieldService.valuesForTicket(ticket);
        Long affectsVersionId = ticketId == null ? (defaultVersion == null ? null : defaultVersion.id())
                : (ticket.affectsVersion == null ? null : ticket.affectsVersion.id);
        return new TicketFormResponse(ticketId == null ? "New ticket" : "Edit ticket",
                ticketId == null ? "/tickets" : "/tickets/" + ticketId, "/tickets", ticketId != null,
                ticketBootstrapService.allCompanyOptions().stream()
                        .map(company -> new CompanyOption(company.id(), company.name())).toList(),
                entitlements.stream()
                        .map(entitlement -> new EntitlementOption(entitlement.id(),
                                entitlementLabel(entitlement.entitlementName(), entitlement.supportLevelName())))
                        .toList(),
                ticketBootstrapService.allCategoryOptions().stream()
                        .map(category -> new CategoryOption(category.id(), category.name())).toList(),
                versions.stream().map(version -> new VersionOption(version.id(), version.name())).toList(),
                ticketId == null ? List.of()
                        : MessageVisibilitySupport.loadMessagesForViewer(ticket, user).stream()
                                .map(this::toMessageSummary).toList(),
                new TicketFormData(ticket.id, ticket.displayTitle(), ticket.status,
                        ticket.company == null ? null : ticket.company.id, selectedEntitlementId,
                        ticket.category == null ? null : ticket.category.id, ticket.externalIssueLink, affectsVersionId,
                        ticket.resolvedVersion == null ? null : ticket.resolvedVersion.id, ticket.rating,
                        ticket.ratingComment),
                customFields);
    }

    @GET
    @Path("/{id}")
    @Transactional
    public TicketFormResponse detail(@PathParam("id") Long id) {
        return bootstrap(id, null);
    }

    private MessageSummary toMessageSummary(Message message) {
        return new MessageSummary(message.id, message.body, formatDate(message.date), message.isPublic);
    }

    private Company determineCompany(Ticket ticket, Long companyId) {
        if (companyId != null) {
            Company selected = Company.findById(companyId);
            if (selected != null) {
                return selected;
            }
        }
        if (ticket != null && ticket.company != null) {
            return ticket.company;
        }
        return Company.find("order by name").firstResult();
    }

    private Long determineEntitlementId(Ticket ticket,
            List<TicketBootstrapService.CompanyEntitlementOption> entitlements) {
        if (ticket != null && ticket.companyEntitlement != null && ticket.companyEntitlement.id != null) {
            return ticket.companyEntitlement.id;
        }
        return entitlements.isEmpty() ? null : entitlements.get(0).id();
    }

    private Long entitlementIdForVersions(Ticket ticket, Long selectedEntitlementId,
            List<TicketBootstrapService.CompanyEntitlementOption> entitlements) {
        if (ticket != null && ticket.companyEntitlement != null && selectedEntitlementId != null
                && selectedEntitlementId.equals(ticket.companyEntitlement.id)) {
            return ticket.companyEntitlement.entitlement == null ? null : ticket.companyEntitlement.entitlement.id;
        }
        if (selectedEntitlementId == null) {
            return null;
        }
        return entitlements.stream().filter(entry -> selectedEntitlementId.equals(entry.id())).findFirst()
                .map(TicketBootstrapService.CompanyEntitlementOption::entitlementId).orElse(null);
    }

    private String entitlementLabel(String entitlementName, String supportLevelName) {
        String resolvedEntitlementName = entitlementName == null ? "Unknown entitlement" : entitlementName;
        String resolvedLevelName = supportLevelName == null ? "No level" : supportLevelName;
        return resolvedEntitlementName + " • " + resolvedLevelName;
    }

    private String formatDate(LocalDateTime date) {
        return date == null ? "-" : DATE_FORMATTER.format(date);
    }

    @RegisterForReflection
    public record TicketListResponse(String title, String createPath, List<TicketListItem> items) {
    }

    @RegisterForReflection
    public record TicketListItem(Long id, String name, String status, String companyName, String requesterName,
            String categoryName, String lastMessageLabel, String detailPath, String editPath,
            String externalIssueLink) {
    }

    @RegisterForReflection
    public record TicketFormResponse(String title, String submitPath, String cancelPath, boolean edit,
            List<CompanyOption> companies, List<EntitlementOption> entitlements, List<CategoryOption> categories,
            List<VersionOption> versions, List<MessageSummary> messages, TicketFormData ticket,
            List<TicketCustomFieldService.CustomFieldView> customFields) {
    }

    @RegisterForReflection
    public record CompanyOption(Long id, String name) {
    }

    @RegisterForReflection
    public record EntitlementOption(Long id, String name) {
    }

    @RegisterForReflection
    public record CategoryOption(Long id, String name) {
    }

    @RegisterForReflection
    public record VersionOption(Long id, String name) {
    }

    @RegisterForReflection
    public record MessageSummary(Long id, String body, String dateLabel, boolean isPublic) {
    }

    @RegisterForReflection
    public record TicketFormData(Long id, String title, String status, Long companyId, Long companyEntitlementId,
            Long categoryId, String externalIssueLink, Long affectsVersionId, Long resolvedVersionId, Integer rating,
            String ratingComment) {
    }
}
