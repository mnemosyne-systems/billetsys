/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.model.Category;
import ai.mnemosyne_systems.model.Company;
import ai.mnemosyne_systems.model.CompanyEntitlement;
import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.model.Version;
import ai.mnemosyne_systems.model.event.Event;
import ai.mnemosyne_systems.service.CrossReferenceService;
import ai.mnemosyne_systems.service.DirectoryService;
import ai.mnemosyne_systems.service.EventService;
import ai.mnemosyne_systems.service.TicketBootstrapService;
import ai.mnemosyne_systems.service.TicketCsvExportService;
import ai.mnemosyne_systems.service.TicketCustomFieldService;
import ai.mnemosyne_systems.service.UserAvailabilityService;
import ai.mnemosyne_systems.util.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Path("/api/superuser/tickets")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("superuser")
public class SuperuserTicketApiResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    CrossReferenceService crossReferenceService;

    @Inject
    SuperuserResource superuserResource;

    @Inject
    EventService eventService;
    @Inject
    TicketCsvExportService csvExportService;

    @Inject
    TicketBootstrapService ticketBootstrapService;

    @Inject
    TicketCustomFieldService ticketCustomFieldService;

    @Inject
    DirectoryService directoryService;

    @Inject
    UserAvailabilityService userAvailabilityService;

    @GET
    @Transactional
    public SupportTicketApiResource.SupportTicketListResponse list(
            @QueryParam("view") @DefaultValue("assigned") String view, @QueryParam("q") String q,
            @QueryParam("page") Integer page, @QueryParam("pageSize") Integer pageSize, @QueryParam("sort") String sort,
            @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        String normalizedView = normalizeView(view);
        List<Ticket> tickets = switch (normalizedView) {
            case "open" -> data.openTickets;
            case "closed" -> data.closedTickets;
            default -> data.assignedTickets;
        };
        String searchTerm = TicketSearchSupport.normalizeSearchTerm(q);
        if (searchTerm != null) {
            tickets = TicketSearchSupport.combineTickets(data.assignedTickets, data.openTickets, data.closedTickets);
        }
        tickets = TicketSearchSupport.filterTicketsBySearch(tickets, searchTerm, user);
        int totalItems = tickets.size();
        List<SupportTicketApiResource.SupportTicketSummary> allSummaries = tickets.stream()
                .map(ticket -> toSummary(ticket, data)).toList();
        List<SupportTicketApiResource.SupportTicketSummary> pageItems = PaginationSupport.sortAndPaginate(allSummaries,
                sort, dir, SupportTicketApiResource.ticketSortColumns(), page, pageSize);
        PaginationSupport.PaginationMeta meta = PaginationSupport.meta(page, pageSize, totalItems);
        String title = switch (normalizedView) {
            case "open" -> "Open tickets";
            case "closed" -> "Closed tickets";
            default -> "Tickets";
        };
        return new SupportTicketApiResource.SupportTicketListResponse(normalizedView, title,
                data.assignedTickets == null ? 0 : data.assignedTickets.size(),
                data.openTickets == null ? 0 : data.openTickets.size(), "/superuser/tickets/new", searchTerm, pageItems,
                meta.page(), meta.pageSize(), meta.totalItems(), meta.totalPages());
    }

    @GET
    @Path("/search")
    @Transactional
    public SupportTicketApiResource.SupportTicketListResponse search(@Context UriInfo uriInfo,
            @QueryParam("page") Integer page, @QueryParam("pageSize") Integer pageSize, @QueryParam("sort") String sort,
            @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        List<Ticket> scoped = TicketSearchSupport.combineTickets(data.assignedTickets, data.openTickets,
                data.closedTickets);
        TicketAdvancedSearchSupport.Criteria criteria = TicketAdvancedSearchSupport.parse(uriInfo, user,
                ticketCustomFieldService);
        List<Ticket> tickets = TicketAdvancedSearchSupport.filter(scoped, criteria, user, data.messageDates,
                ticketCustomFieldService);
        Map<Long, Ticket> displayTickets = TicketAdvancedSearchSupport.indexById(scoped);
        int totalItems = tickets.size();
        List<SupportTicketApiResource.SupportTicketSummary> allSummaries = tickets.stream()
                .map(ticket -> toSummary(displayTickets.getOrDefault(ticket.id, ticket), data)).toList();
        List<SupportTicketApiResource.SupportTicketSummary> pageItems = PaginationSupport.sortAndPaginate(allSummaries,
                sort, dir, SupportTicketApiResource.ticketSortColumns(), page, pageSize);
        PaginationSupport.PaginationMeta meta = PaginationSupport.meta(page, pageSize, totalItems);
        return new SupportTicketApiResource.SupportTicketListResponse("advanced", "Search results",
                data.assignedTickets == null ? 0 : data.assignedTickets.size(),
                data.openTickets == null ? 0 : data.openTickets.size(), "/superuser/tickets/new", criteria.q(),
                pageItems, meta.page(), meta.pageSize(), meta.totalItems(), meta.totalPages());
    }

    @GET
    @Path("/suggest")
    @Transactional
    public SupportTicketApiResource.TicketSuggestionResponse suggest(
            @QueryParam("view") @DefaultValue("assigned") String view, @QueryParam("q") String q,
            @QueryParam("exclude") Long exclude) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        List<Ticket> tickets = TicketSearchSupport.combineTickets(data.assignedTickets, data.openTickets,
                data.closedTickets);
        if (exclude != null) {
            tickets = tickets.stream().filter(t -> t.id != null && !t.id.equals(exclude)).toList();
        }
        return new SupportTicketApiResource.TicketSuggestionResponse(TicketSearchSupport.suggestTickets(tickets, q, 6)
                .stream().map(ticket -> new SupportTicketApiResource.TicketSuggestion(ticket.id, ticket.name,
                        ticket.displayTitle(), "/superuser/tickets/" + ticket.id))
                .toList());
    }

    @GET
    @Path("/export")
    @Transactional
    @Produces("text/csv")
    public Response export(@QueryParam("view") @DefaultValue("assigned") String view, @QueryParam("q") String q,
            @QueryParam("sort") String sort, @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        String normalizedView = normalizeView(view);

        List<Ticket> tickets;

        if (normalizedView.equals("open")) {
            tickets = data.openTickets;
        } else if (normalizedView.equals("closed")) {
            tickets = data.closedTickets;
        } else {
            tickets = data.assignedTickets;
        }
        String searchTerm = TicketSearchSupport.normalizeSearchTerm(q);
        if (searchTerm != null) {
            tickets = TicketSearchSupport.combineTickets(data.assignedTickets, data.openTickets, data.closedTickets);
        }
        tickets = TicketSearchSupport.filterTicketsBySearch(tickets, searchTerm, user);
        List<SupportTicketApiResource.SupportTicketSummary> allSummaries = tickets.stream()
                .map(ticket -> toSummary(ticket, data)).toList();
        List<SupportTicketApiResource.SupportTicketSummary> sorted = PaginationSupport.sortOnly(allSummaries, sort, dir,
                SupportTicketApiResource.ticketSortColumns());
        byte[] csv = csvExportService.exportSummaries(sorted);
        return Response.ok(csv)
                .header("Content-Disposition", "attachment; filename=\"tickets-" + normalizedView + ".csv\"").build();
    }

    @GET
    @Path("/search/export")
    @Transactional
    @Produces("text/csv")
    public Response searchExport(@Context UriInfo uriInfo, @QueryParam("sort") String sort,
            @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        List<Ticket> scoped = TicketSearchSupport.combineTickets(data.assignedTickets, data.openTickets,
                data.closedTickets);
        TicketAdvancedSearchSupport.Criteria criteria = TicketAdvancedSearchSupport.parse(uriInfo, user,
                ticketCustomFieldService);
        List<Ticket> tickets = TicketAdvancedSearchSupport.filter(scoped, criteria, user, data.messageDates,
                ticketCustomFieldService);
        Map<Long, Ticket> displayTickets = TicketAdvancedSearchSupport.indexById(scoped);
        List<SupportTicketApiResource.SupportTicketSummary> all = tickets.stream()
                .map(ticket -> toSummary(displayTickets.getOrDefault(ticket.id, ticket), data)).toList();
        byte[] csv = csvExportService.exportSummaries(
                PaginationSupport.sortOnly(all, sort, dir, SupportTicketApiResource.ticketSortColumns()));
        return Response.ok(csv).header("Content-Disposition", "attachment; filename=\"tickets-search.csv\"").build();
    }

    @GET
    @Path("/bootstrap")
    @Transactional
    public SupportTicketApiResource.SupportTicketBootstrapResponse bootstrap(@QueryParam("companyId") Long companyId,
            @QueryParam("companyEntitlementId") Long companyEntitlementId,
            @QueryParam("allVersions") @DefaultValue("false") boolean allVersions) {
        User user = currentUser.get();
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        List<Company> companies = directoryService.allowedCompanies(user);
        Company selectedCompany = selectCompany(companies, companyId);
        List<TicketBootstrapService.CompanyEntitlementOption> entitlements = selectedCompany == null ? List.of()
                : ticketBootstrapService.orderedEntitlementOptionsForCompany(selectedCompany.id);
        Long selectedCompanyEntitlementId = TicketBootstrapService.selectEntitlementId(entitlements,
                companyEntitlementId);
        Long versionsEntitlementId = entitlementIdForVersions(selectedCompanyEntitlementId, entitlements);
        List<TicketBootstrapService.VersionOption> versions = allVersions
                ? ticketBootstrapService
                        .versionOptionsForCompanies(companies.stream().map(company -> company.id).toList())
                : versionsEntitlementId == null ? List.of()
                        : ticketBootstrapService.versionOptionsForEntitlement(versionsEntitlementId);
        TicketBootstrapService.VersionOption defaultVersion = TicketBootstrapService
                .selectDefaultVersionOption(versions);
        Category defaultCategory = Category.findDefault();
        return new SupportTicketApiResource.SupportTicketBootstrapResponse(
                data.assignedTickets == null ? 0 : data.assignedTickets.size(),
                data.openTickets == null ? 0 : data.openTickets.size(),
                selectedCompany == null ? null : selectedCompany.id,
                selectedCompany == null ? "" : Ticket.previewNextName(selectedCompany), "",
                companies.stream().map(company -> new SupportTicketApiResource.CompanyOption(company.id, company.name))
                        .toList(),
                entitlements.stream().map(this::toEntitlementOption).toList(), selectedCompanyEntitlementId,
                ticketBootstrapService.allCategoryOptions().stream().map(this::toCategoryOption).toList(),
                defaultCategory == null ? null : defaultCategory.id,
                defaultVersion == null ? null
                        : new SupportTicketApiResource.VersionOption(defaultVersion.id(), defaultVersion.name(),
                                defaultVersion.date() == null ? null : defaultVersion.date().toString()),
                versions.stream()
                        .map(version -> new SupportTicketApiResource.VersionOption(version.id(), version.name(),
                                version.date() == null ? null : version.date().toString()))
                        .toList(),
                "/superuser/tickets", TicketCustomFieldService.toViews(ticketCustomFieldService.activeDefinitions()));
    }

    private Long entitlementIdForVersions(Long selectedEntitlementId,
            List<TicketBootstrapService.CompanyEntitlementOption> entitlements) {
        if (selectedEntitlementId == null) {
            return null;
        }
        return entitlements.stream().filter(entry -> selectedEntitlementId.equals(entry.id())).findFirst()
                .map(TicketBootstrapService.CompanyEntitlementOption::entitlementId).orElse(null);
    }

    private List<TicketBootstrapService.VersionOption> detailVersions(Ticket ticket) {
        Long entitlementId = ticket == null || ticket.companyEntitlement == null
                || ticket.companyEntitlement.entitlement == null ? null : ticket.companyEntitlement.entitlement.id;
        return entitlementId == null ? List.of() : ticketBootstrapService.versionOptionsForEntitlement(entitlementId);
    }

    @GET
    @Path("/{id}")
    @Transactional
    public UserTicketApiResource.RoleTicketDetailResponse detail(@PathParam("id") Long id) {
        User user = currentUser.get();
        Ticket ticket = superuserResource.findTicketForSuperuser(user, id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        SuperuserResource.SupportTicketData data = superuserResource.buildTicketDataForUser(user);
        List<Message> messages = MessageVisibilitySupport.loadMessagesForViewer(ticket, user);
        List<User> supportUsers = User
                .find("select u from Ticket t join t.supportUsers u where t = ?1 order by u.email", ticket).list();
        List<User> secondaryUsers = ticket.company == null ? new ArrayList<>()
                : User.find(
                        "select distinct u from Company c join c.users u where c = ?1 and lower(u.type) = ?2 order by u.email",
                        ticket.company, User.TYPE_SUPERUSER).list();

        Company ownerCompany = OwnerResource.findOwnerCompany();
        List<User> externalUsers = ownerCompany == null ? List.of()
                : User.find(
                        "select distinct u from Company c join c.users u, Ticket t join t.externalUsers tu where t = ?1 and c = ?2 and u = tu order by u.fullName",
                        ticket, ownerCompany).list();

        List<User> userUsers = ticket.company == null ? List.of()
                : User.find(
                        "select distinct u from Company c join c.users u, Ticket t join t.userUsers tu where t = ?1 and c = ?2 and u = tu order by u.fullName",
                        ticket, ticket.company).list();

        java.util.Map<Long, Ticket> ticketCache = crossReferenceService
                .preloadReferencedTickets(messages.stream().map(m -> m.body).toList(), user);
        List<Event> rawEvents = eventService.getTicketTimeline(ticket.id, user);
        List<String> availabilityWarnings = userAvailabilityService.getWarningsForTicket(ticket);
        List<SupportTicketApiResource.EventEntry> eventEntries = rawEvents.stream()
                .map(event -> toEventEntry(event, user)).toList();

        return new UserTicketApiResource.RoleTicketDetailResponse(ticket.id, ticket.name, ticket.displayTitle(),
                TicketSearchSupport.displayStatus(ticket.status, user),
                data.assignedTickets == null ? 0 : data.assignedTickets.size(),
                data.openTickets == null ? 0 : data.openTickets.size(),
                ticket.company == null ? null : ticket.company.id, ticket.company == null ? null : ticket.company.name,
                ticket.category == null ? null : ticket.category.id,
                ticket.category == null ? null : ticket.category.name,
                ticket.companyEntitlement == null ? null : ticket.companyEntitlement.id,
                ticket.companyEntitlement == null || ticket.companyEntitlement.entitlement == null ? null
                        : ticket.companyEntitlement.entitlement.name,
                superuserResource.resolveLowestEntitlementLevelName(ticket), ticket.externalIssueLink,
                ticket.affectsVersion == null ? null : ticket.affectsVersion.id,
                ticket.resolvedVersion == null ? null : ticket.resolvedVersion.id, ticket.rating, ticket.ratingComment,
                detailVersions(ticket).stream()
                        .map(version -> new SupportTicketApiResource.VersionOption(version.id(), version.name(),
                                version.date() == null ? null : version.date().toString()))
                        .toList(),
                ticketBootstrapService.allCategoryOptions().stream().map(this::toCategoryOption).toList(),
                supportUsers.stream().map(this::toUserReference).toList(), "Superusers",
                secondaryUsers.stream().map(this::toUserReference).toList(),
                messages.stream().map(m -> toMessageEntry(m, ticketCache)).toList(),
                superuserResource.isEntitlementExpired(ticket), "/superuser/tickets/" + ticket.id,
                "/superuser/tickets/" + ticket.id + "/messages", "/tickets/export/" + ticket.id,
                List.of("Open", "Assigned", "In Progress", "Resolved", "Closed"), false, false, false, true, true,
                externalUsers.stream().map(this::toUserReference).toList(),
                userUsers.stream().map(this::toUserReference).toList(), eventEntries, availabilityWarnings,
                ticketCustomFieldService.valuesForTicket(ticket), false);
    }

    @GET
    @Path("/{id}/references")
    @Transactional
    public CrossReferenceService.CrossReferencesResponse references(@PathParam("id") Long id) {
        User user = currentUser.get();
        Ticket ticket = superuserResource.findTicketForSuperuser(user, id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        return crossReferenceService.getReferences(ticket, superuserResource.accessibleTicketIds(user),
                "/superuser/tickets/", user);
    }

    private SupportTicketApiResource.SupportTicketSummary toSummary(Ticket ticket,
            SuperuserResource.SupportTicketData data) {
        User assignedSupport = data.supportAssignmentUsers.get(ticket.id);
        return new SupportTicketApiResource.SupportTicketSummary(ticket.id, ticket.name, ticket.displayTitle(),
                TicketSearchSupport.displayStatus(ticket.status, currentUser.get()),
                data.messageDateLabels.get(ticket.id),
                data.messageDates.get(ticket.id) == null ? null : data.messageDates.get(ticket.id).toString(),
                data.messageDirectionArrows.get(ticket.id), data.slaColors.get(ticket.id),
                ticket.category == null ? null : ticket.category.name,
                assignedSupport == null ? null : toUserReference(assignedSupport),
                ticket.company == null ? null : ticket.company.id, ticket.company == null ? null : ticket.company.name,
                ticket.companyEntitlement == null || ticket.companyEntitlement.entitlement == null ? null
                        : ticket.companyEntitlement.entitlement.name,
                ticket.companyEntitlement == null || ticket.companyEntitlement.supportLevel == null ? null
                        : ticket.companyEntitlement.supportLevel.name,
                ticket.affectsVersion == null ? null : ticket.affectsVersion.name,
                ticket.resolvedVersion == null ? null : ticket.resolvedVersion.name, "/superuser/tickets/" + ticket.id,
                ticket.company == null ? null : "/superuser/companies/" + ticket.company.id);
    }

    private SupportTicketApiResource.EntitlementOption toEntitlementOption(
            TicketBootstrapService.CompanyEntitlementOption entry) {
        return new SupportTicketApiResource.EntitlementOption(entry.id(), entry.entitlementName(),
                entry.supportLevelName());
    }

    private SupportTicketApiResource.CategoryOption toCategoryOption(TicketBootstrapService.CategoryOption category) {
        return new SupportTicketApiResource.CategoryOption(category.id(), category.name());
    }

    private SupportTicketApiResource.UserReference toUserReference(User user) {
        return new SupportTicketApiResource.UserReference(user.id, user.name, user.getDisplayName(), user.fullName,
                user.email, user.type, user.country == null ? null : user.country.name,
                user.timezone == null ? null : user.timezone.name, user.logoBase64, userPath(user), user.active);
    }

    private SupportTicketApiResource.MessageEntry toMessageEntry(Message message,
            java.util.Map<Long, Ticket> ticketCache) {
        String transformedBody = crossReferenceService.transformBody(message.body, "/superuser/tickets/", ticketCache);
        return new SupportTicketApiResource.MessageEntry(message.id, transformedBody,
                message.date == null ? null : SupportTicketViewSupport.formatDate(message.date),
                message.date == null ? null : message.date.toString(),
                message.author == null ? null : toUserReference(message.author), message.isPublic,
                message.attachments == null ? List.of()
                        : message.attachments.stream().map(this::toAttachmentEntry).toList());
    }

    private SupportTicketApiResource.AttachmentEntry toAttachmentEntry(Attachment attachment) {
        return new SupportTicketApiResource.AttachmentEntry(attachment.id, attachment.name, attachment.mimeType,
                attachment.sizeLabel(), "/attachments/" + attachment.id);
    }

    private String normalizeView(String view) {
        if ("open".equalsIgnoreCase(view)) {
            return "open";
        }
        if ("closed".equalsIgnoreCase(view)) {
            return "closed";
        }
        return "assigned";
    }

    private Company selectCompany(List<Company> companies, Long companyId) {
        if (companies == null || companies.isEmpty()) {
            return null;
        }
        if (companyId == null) {
            return companies.get(0);
        }
        return companies.stream().filter(company -> company.id != null && company.id.equals(companyId)).findFirst()
                .orElse(companies.get(0));
    }

    private String userPath(User user) {
        if (user == null || user.id == null || user.type == null) {
            return null;
        }
        String type = user.type.trim().toLowerCase(Locale.ENGLISH);
        return switch (type) {
            case User.TYPE_SUPPORT -> "/superuser/support-users/" + user.id;
            case User.TYPE_SUPERUSER -> "/superuser/superuser-users/" + user.id;
            default -> "/superuser/user-profiles/" + user.id;
        };
    }

    private SupportTicketApiResource.EventEntry toEventEntry(Event event, User viewer) {
        User user = event.userId == null ? null : User.findById(event.userId);
        return new SupportTicketApiResource.EventEntry(event.id,
                event.eventType == null ? null : EventService.visibleValue(event, viewer),
                event.createdAt == null ? null : SupportTicketViewSupport.formatDate(event.createdAt),
                user == null ? null : toUserReference(user));
    }
}
