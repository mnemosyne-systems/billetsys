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
import ai.mnemosyne_systems.service.CrossReferenceService;
import ai.mnemosyne_systems.service.TicketCsvExportService;
import ai.mnemosyne_systems.model.event.Event;
import ai.mnemosyne_systems.service.EventService;
import ai.mnemosyne_systems.service.TicketBootstrapService;
import ai.mnemosyne_systems.service.TicketCustomFieldService;
import ai.mnemosyne_systems.service.UserAvailabilityService;
import ai.mnemosyne_systems.util.CurrentUser;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Path("/api/support/tickets")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("support")
public class SupportTicketApiResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    CrossReferenceService crossReferenceService;
    @Inject
    EventService eventService;
    @Inject
    TicketCsvExportService csvExportService;

    @Inject
    TicketBootstrapService ticketBootstrapService;

    @Inject
    UserAvailabilityService userAvailabilityService;

    @Inject
    TicketCustomFieldService ticketCustomFieldService;

    @GET
    @Transactional
    public SupportTicketListResponse list(@QueryParam("view") @DefaultValue("assigned") String view,
            @QueryParam("q") String q, @QueryParam("page") Integer page, @QueryParam("pageSize") Integer pageSize,
            @QueryParam("sort") String sort, @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketData data = SupportTicketViewSupport.buildTicketData(user);
        SupportTicketViewSupport.SupportTicketCounts counts = SupportTicketViewSupport.loadTicketCounts(user);
        String normalizedView = normalizeView(view);
        List<Ticket> tickets = ticketsForView(data, normalizedView);
        String searchTerm = TicketSearchSupport.normalizeSearchTerm(q);
        if (searchTerm != null) {
            tickets = TicketSearchSupport.combineTickets(data.assignedTickets(), data.openTickets(),
                    data.closedTickets());
        }
        tickets = TicketSearchSupport.filterTicketsBySearch(tickets, searchTerm, user);
        int totalItems = tickets.size();
        List<SupportTicketSummary> allSummaries = tickets.stream().map(ticket -> toSummary(ticket, data)).toList();
        List<SupportTicketSummary> pageItems = PaginationSupport.sortAndPaginate(allSummaries, sort, dir,
                ticketSortColumns(), page, pageSize);
        PaginationSupport.PaginationMeta meta = PaginationSupport.meta(page, pageSize, totalItems);
        String title = viewTitle(normalizedView);
        return new SupportTicketListResponse(normalizedView, title, counts.assignedCount(), counts.openCount(),
                "/support/tickets/new", searchTerm, pageItems, meta.page(), meta.pageSize(), meta.totalItems(),
                meta.totalPages());
    }

    @GET
    @Path("/search")
    @Transactional
    public SupportTicketListResponse search(@Context UriInfo uriInfo, @QueryParam("view") String view,
            @QueryParam("page") Integer page, @QueryParam("pageSize") Integer pageSize, @QueryParam("sort") String sort,
            @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketData data = SupportTicketViewSupport.buildTicketData(user);
        SupportTicketViewSupport.SupportTicketCounts counts = SupportTicketViewSupport.loadTicketCounts(user);
        List<Ticket> scoped = searchScope(data, view);
        TicketAdvancedSearchSupport.Criteria criteria = TicketAdvancedSearchSupport.parse(uriInfo, user,
                ticketCustomFieldService);
        List<Ticket> tickets = TicketAdvancedSearchSupport.filter(scoped, criteria, user, data.messageDates(),
                ticketCustomFieldService);
        Map<Long, Ticket> displayTickets = TicketAdvancedSearchSupport.indexById(scoped);
        int totalItems = tickets.size();
        List<SupportTicketSummary> allSummaries = tickets.stream()
                .map(ticket -> toSummary(displayTickets.getOrDefault(ticket.id, ticket), data)).toList();
        List<SupportTicketSummary> pageItems = PaginationSupport.sortAndPaginate(allSummaries, sort, dir,
                ticketSortColumns(), page, pageSize);
        PaginationSupport.PaginationMeta meta = PaginationSupport.meta(page, pageSize, totalItems);
        String normalizedView = view == null ? "advanced" : normalizeView(view);
        String title = view == null ? "Search results" : viewTitle(normalizedView);
        return new SupportTicketListResponse(normalizedView, title, counts.assignedCount(), counts.openCount(),
                "/support/tickets/new", criteria.q(), pageItems, meta.page(), meta.pageSize(), meta.totalItems(),
                meta.totalPages());
    }

    @GET
    @Path("/suggest")
    @Transactional
    public TicketSuggestionResponse suggest(@QueryParam("view") @DefaultValue("assigned") String view,
            @QueryParam("q") String q, @QueryParam("exclude") Long exclude) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketData data = SupportTicketViewSupport.buildTicketData(user);
        String normalizedView = normalizeView(view);
        List<Ticket> tickets = TicketSearchSupport.combineTickets(data.assignedTickets(), data.openTickets(),
                data.closedTickets());
        if (exclude != null) {
            tickets = tickets.stream().filter(t -> t.id != null && !t.id.equals(exclude)).toList();
        }
        return new TicketSuggestionResponse(
                TicketSearchSupport.suggestTickets(tickets, q, 6).stream().map(ticket -> new TicketSuggestion(ticket.id,
                        ticket.name, ticket.displayTitle(), "/support/tickets/" + ticket.id)).toList());
    }

    @GET
    @Path("/export")
    @Transactional
    @Produces("text/csv")
    public Response export(@QueryParam("view") @DefaultValue("assigned") String view, @QueryParam("q") String q,
            @QueryParam("sort") String sort, @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketData data = SupportTicketViewSupport.buildTicketData(user);

        String normalizedView = normalizeView(view);

        List<Ticket> tickets;

        if (normalizedView.equals("open")) {
            tickets = data.openTickets();
        } else if (normalizedView.equals("closed")) {
            tickets = data.closedTickets();
        } else {
            tickets = data.assignedTickets();
        }

        String searchTerm = TicketSearchSupport.normalizeSearchTerm(q);
        if (searchTerm != null) {
            tickets = TicketSearchSupport.combineTickets(data.assignedTickets(), data.openTickets(),
                    data.closedTickets());
        }
        tickets = TicketSearchSupport.filterTicketsBySearch(tickets, searchTerm, user);
        List<SupportTicketSummary> all = tickets.stream().map(ticket -> toSummary(ticket, data)).toList();
        List<SupportTicketSummary> sorted = PaginationSupport.sortOnly(all, sort, dir, ticketSortColumns());
        byte[] csv = csvExportService.exportSummaries(sorted);
        return Response.ok(csv)
                .header("Content-Disposition", "attachment; filename=\"tickets-" + normalizedView + ".csv\"").build();
    }

    @GET
    @Path("/search/export")
    @Transactional
    @Produces("text/csv")
    public Response searchExport(@Context UriInfo uriInfo, @QueryParam("view") String view,
            @QueryParam("sort") String sort, @QueryParam("dir") String dir) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketData data = SupportTicketViewSupport.buildTicketData(user);
        List<Ticket> scoped = searchScope(data, view);
        TicketAdvancedSearchSupport.Criteria criteria = TicketAdvancedSearchSupport.parse(uriInfo, user,
                ticketCustomFieldService);
        List<Ticket> tickets = TicketAdvancedSearchSupport.filter(scoped, criteria, user, data.messageDates(),
                ticketCustomFieldService);
        Map<Long, Ticket> displayTickets = TicketAdvancedSearchSupport.indexById(scoped);
        List<SupportTicketSummary> all = tickets.stream()
                .map(ticket -> toSummary(displayTickets.getOrDefault(ticket.id, ticket), data)).toList();
        byte[] csv = csvExportService.exportSummaries(PaginationSupport.sortOnly(all, sort, dir, ticketSortColumns()));
        String fileName = "tickets-" + (view == null ? "search" : normalizeView(view)) + ".csv";
        return Response.ok(csv).header("Content-Disposition", "attachment; filename=\"" + fileName + "\"").build();
    }

    @GET
    @Path("/bootstrap")
    @Transactional
    public SupportTicketBootstrapResponse bootstrap(@QueryParam("companyId") Long companyId,
            @QueryParam("companyEntitlementId") Long companyEntitlementId,
            @QueryParam("allVersions") @DefaultValue("false") boolean allVersions) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketCounts counts = SupportTicketViewSupport.loadTicketCounts(user);
        List<TicketBootstrapService.CompanyOption> companies = ticketBootstrapService.allCompanyOptions();
        Long selectedCompanyId = TicketBootstrapService.selectCompanyId(companies, companyId);
        Company selectedCompany = selectedCompanyId == null ? null : Company.findById(selectedCompanyId);
        List<TicketBootstrapService.CompanyEntitlementOption> entitlements = selectedCompanyId == null ? List.of()
                : ticketBootstrapService.orderedEntitlementOptionsForCompany(selectedCompanyId);
        Long selectedCompanyEntitlementId = TicketBootstrapService.selectEntitlementId(entitlements,
                companyEntitlementId);
        Long versionsEntitlementId = entitlementIdForVersions(selectedCompanyEntitlementId, entitlements);
        List<TicketBootstrapService.VersionOption> versions = allVersions
                ? ticketBootstrapService.versionOptionsForCompanies(
                        companies.stream().map(TicketBootstrapService.CompanyOption::id).toList())
                : versionsEntitlementId == null ? List.of()
                        : ticketBootstrapService.versionOptionsForEntitlement(versionsEntitlementId);
        TicketBootstrapService.VersionOption defaultVersion = TicketBootstrapService
                .selectDefaultVersionOption(versions);
        Category defaultCategory = Category.findDefault();
        return new SupportTicketBootstrapResponse(counts.assignedCount(), counts.openCount(), selectedCompanyId,
                selectedCompany == null ? "" : Ticket.previewNextName(selectedCompany), "",
                companies.stream().map(company -> new CompanyOption(company.id(), company.name())).toList(),
                entitlements.stream().map(this::toEntitlementOption).toList(), selectedCompanyEntitlementId,
                ticketBootstrapService.allCategoryOptions().stream().map(this::toCategoryOption).toList(),
                defaultCategory == null ? null : defaultCategory.id,
                defaultVersion == null ? null
                        : new VersionOption(defaultVersion.id(), defaultVersion.name(),
                                defaultVersion.date() == null ? null : defaultVersion.date().toString()),
                versions.stream()
                        .map(version -> new VersionOption(version.id(), version.name(),
                                version.date() == null ? null : version.date().toString()))
                        .toList(),
                "/support/tickets", TicketCustomFieldService.toViews(ticketCustomFieldService.activeDefinitions()));
    }

    private Long entitlementIdForVersions(Long selectedEntitlementId,
            List<TicketBootstrapService.CompanyEntitlementOption> entitlements) {
        if (selectedEntitlementId == null) {
            return null;
        }
        return entitlements.stream().filter(entry -> selectedEntitlementId.equals(entry.id())).findFirst()
                .map(TicketBootstrapService.CompanyEntitlementOption::entitlementId).orElse(null);
    }

    @GET
    @Path("/{id}")
    @Transactional
    public SupportTicketDetailResponse detail(@PathParam("id") Long id) {
        User user = currentUser.get();
        SupportTicketViewSupport.SupportTicketCounts counts = SupportTicketViewSupport.loadTicketCounts(user);
        Ticket ticket = Ticket.findById(id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        assignCompanyTams(ticket);
        String displayStatus = normalizeStatus(ticket.status);
        List<User> supportUsers = User
                .find("select u from Ticket t join t.supportUsers u where t = ?1 order by u.email", ticket).list();
        List<User> tamUsers = User.find(
                "select distinct u from Company c join c.users u where c = ?1 and lower(u.type) = ?2 order by u.email",
                ticket.company, User.TYPE_TAM).list();
        mergeTicketTams(ticket, tamUsers);

        Company ownerCompany = OwnerResource.findOwnerCompany();
        List<User> externalUsers = ownerCompany == null ? List.of()
                : User.find(
                        "select distinct u from Company c join c.users u, Ticket t join t.externalUsers tu where t = ?1 and c = ?2 and u = tu order by u.fullName",
                        ticket, ownerCompany).list();
        List<Message> messages = SupportTicketViewSupport.loadMessages(ticket, user);
        java.util.Map<Long, Ticket> ticketCache = crossReferenceService
                .preloadReferencedTickets(messages.stream().map(m -> m.body).toList(), user);
        List<MessageEntry> messageEntries = messages.stream().map(m -> toMessageEntry(m, ticketCache)).toList();
        List<Event> rawEvents = eventService.getAllChangesToEntity(ticket.id);
        List<EventEntry> eventEntries = rawEvents.stream().map(this::toEventEntry).toList();
        List<String> availabilityWarnings = userAvailabilityService.getWarningsForTicket(ticket);
        return new SupportTicketDetailResponse(ticket.id, ticket.name, ticket.displayTitle(), displayStatus,
                counts.assignedCount(), counts.openCount(), ticket.company == null ? null : ticket.company.id,
                ticket.company == null ? null : ticket.company.name,
                ticket.category == null ? null : ticket.category.id,
                ticket.category == null ? null : ticket.category.name,
                ticket.companyEntitlement == null ? null : ticket.companyEntitlement.id,
                ticket.companyEntitlement == null || ticket.companyEntitlement.entitlement == null ? null
                        : ticket.companyEntitlement.entitlement.name,
                ticket.companyEntitlement == null || ticket.companyEntitlement.supportLevel == null ? null
                        : ticket.companyEntitlement.supportLevel.name,
                ticket.externalIssueLink, ticket.affectsVersion == null ? null : ticket.affectsVersion.id,
                ticket.resolvedVersion == null ? null : ticket.resolvedVersion.id, ticket.rating, ticket.ratingComment,
                detailVersions(ticket).stream()
                        .map(version -> new VersionOption(version.id(), version.name(),
                                version.date() == null ? null : version.date().toString()))
                        .toList(),
                ticketBootstrapService.allCategoryOptions().stream().map(this::toCategoryOption).toList(),
                supportUsers.stream().map(this::toUserReference).toList(),
                tamUsers.stream().map(this::toUserReference).toList(), messageEntries,
                SupportTicketViewSupport.isEntitlementExpired(ticket), "/support/tickets/" + ticket.id,
                "/support/tickets/" + ticket.id + "/messages", "/tickets/export/" + ticket.id,
                List.of("Open", "Assigned", "In Progress", "Waiting for External Feedback", "Resolved", "Closed"),
                externalUsers.stream().map(this::toUserReference).toList(), eventEntries, availabilityWarnings,
                ticketCustomFieldService.valuesForTicket(ticket), !"Closed".equalsIgnoreCase(ticket.status));
    }

    @GET
    @Path("/{id}/references")
    @Transactional
    public CrossReferenceService.CrossReferencesResponse references(@PathParam("id") Long id) {
        Ticket ticket = Ticket.findById(id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        return crossReferenceService.getReferences(ticket, null, "/support/tickets/", currentUser.get());
    }

    /** Without a view the search covers every ticket list of the user; with one it only narrows that list. */
    private List<Ticket> searchScope(SupportTicketViewSupport.SupportTicketData data, String view) {
        if (view == null) {
            return TicketSearchSupport.combineTickets(data.assignedTickets(), data.openTickets(), data.closedTickets());
        }
        return ticketsForView(data, normalizeView(view));
    }

    private List<Ticket> ticketsForView(SupportTicketViewSupport.SupportTicketData data, String normalizedView) {
        return switch (normalizedView) {
            case "open" -> data.openTickets();
            case "closed" -> data.closedTickets();
            default -> data.assignedTickets();
        };
    }

    private String viewTitle(String normalizedView) {
        return switch (normalizedView) {
            case "open" -> "Open tickets";
            case "closed" -> "Closed tickets";
            default -> "Tickets";
        };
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

    static java.util.Map<String, PaginationSupport.SortColumn<SupportTicketSummary>> ticketSortColumns() {
        return java.util.Map
                .ofEntries(
                        java.util.Map.entry("name",
                                PaginationSupport.sortColumn(SupportTicketSummary::name,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("title",
                                PaginationSupport.sortColumn(SupportTicketSummary::title,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("date",
                                PaginationSupport.sortColumn(SupportTicketSummary::messageDateSortKey,
                                        java.util.Comparator.naturalOrder())),
                        java.util.Map.entry("status",
                                PaginationSupport.sortColumn(SupportTicketSummary::status,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("category",
                                PaginationSupport.sortColumn(SupportTicketSummary::categoryName,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("company",
                                PaginationSupport.sortColumn(SupportTicketSummary::companyName,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("entitlement",
                                PaginationSupport.sortColumn(SupportTicketSummary::entitlementName,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("level",
                                PaginationSupport.sortColumn(SupportTicketSummary::levelName,
                                        String.CASE_INSENSITIVE_ORDER)),
                        java.util.Map.entry("affects", PaginationSupport
                                .sortColumn(SupportTicketSummary::affectsVersionName, String.CASE_INSENSITIVE_ORDER)));
    }

    private SupportTicketSummary toSummary(Ticket ticket, SupportTicketViewSupport.SupportTicketData data) {
        User assignedSupport = data.supportAssignmentUsers().get(ticket.id);
        return new SupportTicketSummary(ticket.id, ticket.name, ticket.displayTitle(), ticket.status,
                data.messageDateLabels().get(ticket.id),
                data.messageDates().get(ticket.id) == null ? null : data.messageDates().get(ticket.id).toString(),
                data.messageDirectionArrows().get(ticket.id), data.slaColors().get(ticket.id),
                ticket.category == null ? null : ticket.category.name,
                assignedSupport == null ? null : toUserReference(assignedSupport),
                ticket.company == null ? null : ticket.company.id, ticket.company == null ? null : ticket.company.name,
                ticket.companyEntitlement == null || ticket.companyEntitlement.entitlement == null ? null
                        : ticket.companyEntitlement.entitlement.name,
                ticket.companyEntitlement == null || ticket.companyEntitlement.supportLevel == null ? null
                        : ticket.companyEntitlement.supportLevel.name,
                ticket.affectsVersion == null ? null : ticket.affectsVersion.name,
                ticket.resolvedVersion == null ? null : ticket.resolvedVersion.name, "/support/tickets/" + ticket.id,
                ticket.company == null ? null : "/support/companies/" + ticket.company.id);
    }

    private EntitlementOption toEntitlementOption(TicketBootstrapService.CompanyEntitlementOption entry) {
        return new EntitlementOption(entry.id(), entry.entitlementName(), entry.supportLevelName());
    }

    private CategoryOption toCategoryOption(TicketBootstrapService.CategoryOption category) {
        return new CategoryOption(category.id(), category.name());
    }

    private UserReference toUserReference(User user) {
        return new UserReference(user.id, user.name, user.getDisplayName(), user.fullName, user.email, user.type,
                user.country == null ? null : user.country.name, user.timezone == null ? null : user.timezone.name,
                user.logoBase64, userPath(user), user.active);
    }

    private MessageEntry toMessageEntry(Message message, java.util.Map<Long, Ticket> ticketCache) {
        String transformedBody = crossReferenceService.transformBody(message.body, "/support/tickets/", ticketCache);
        return new MessageEntry(message.id, transformedBody,
                message.date == null ? null : SupportTicketViewSupport.formatDate(message.date),
                message.date == null ? null : message.date.toString(),
                message.author == null ? null : toUserReference(message.author), message.isPublic,
                message.attachments == null ? List.of()
                        : message.attachments.stream().map(this::toAttachmentEntry).toList());
    }

    private EventEntry toEventEntry(Event event) {
        User user = event.userId == null ? null : User.findById(event.userId);
        return new EventEntry(event.id, event.eventType == null ? null : event.eventValue,
                event.createdAt == null ? null : SupportTicketViewSupport.formatDate(event.createdAt),
                user == null ? null : toUserReference(user));
    }

    private AttachmentEntry toAttachmentEntry(Attachment attachment) {
        return new AttachmentEntry(attachment.id, attachment.name, attachment.mimeType, attachment.sizeLabel(),
                "/attachments/" + attachment.id);
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "Open";
        }
        return status;
    }

    private List<TicketBootstrapService.VersionOption> detailVersions(Ticket ticket) {
        Long entitlementId = ticket == null || ticket.companyEntitlement == null
                || ticket.companyEntitlement.entitlement == null ? null : ticket.companyEntitlement.entitlement.id;
        return entitlementId == null ? List.of() : ticketBootstrapService.versionOptionsForEntitlement(entitlementId);
    }

    private void assignCompanyTams(Ticket ticket) {
        if (ticket == null || ticket.company == null) {
            return;
        }
        List<User> tams = User.find("select u from Company c join c.users u where c = ?1 and lower(u.type) = ?2",
                ticket.company, User.TYPE_TAM).list();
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

    private void mergeTicketTams(Ticket ticket, List<User> tamUsers) {
        List<User> ticketTams = User
                .find("select u from Ticket t join t.tamUsers u where t = ?1 order by u.email", ticket).list();
        if (ticketTams.isEmpty()) {
            return;
        }
        Set<Long> seenIds = new HashSet<>();
        for (User existing : tamUsers) {
            if (existing.id != null) {
                seenIds.add(existing.id);
            }
        }
        for (User existing : ticketTams) {
            if (existing.id != null && !seenIds.contains(existing.id)) {
                tamUsers.add(existing);
            }
        }
    }

    private String userPath(User user) {
        if (user == null || user.id == null || user.type == null) {
            return null;
        }
        String type = user.type.trim().toLowerCase(Locale.ENGLISH);
        return switch (type) {
            case User.TYPE_SUPPORT -> "/support/support-users/" + user.id;
            case User.TYPE_SUPERUSER -> "/support/superuser-users/" + user.id;
            case User.TYPE_TAM -> "/support/tam-users/" + user.id;
            default -> "/support/user-profiles/" + user.id;
        };
    }

    @RegisterForReflection
    public record SupportTicketListResponse(String view, String title, int assignedCount, int openCount,
            String createPath, String searchTerm, List<SupportTicketSummary> items, int page, int pageSize,
            int totalItems, int totalPages) {
    }

    @RegisterForReflection
    public record TicketSuggestionResponse(List<TicketSuggestion> items) {
    }

    @RegisterForReflection
    public record TicketSuggestion(Long id, String name, String title, String detailPath) {
    }

    @RegisterForReflection
    public record SupportTicketSummary(Long id, String name, String title, String status, String messageDateLabel,
            String messageDateSortKey, String messageDirectionArrow, String slaColor, String categoryName,
            UserReference supportUser, Long companyId, String companyName, String entitlementName, String levelName,
            String affectsVersionName, String resolvedVersionName, String detailPath, String companyPath) {
    }

    @RegisterForReflection
    public record SupportTicketBootstrapResponse(int assignedCount, int openCount, Long selectedCompanyId,
            String ticketName, String title, List<CompanyOption> companies, List<EntitlementOption> companyEntitlements,
            Long selectedCompanyEntitlementId, List<CategoryOption> categories, Long defaultCategoryId,
            VersionOption defaultAffectsVersion, List<VersionOption> versions, String submitPath,
            List<TicketCustomFieldService.CustomFieldView> customFields) {
    }

    @RegisterForReflection
    public record RedirectResponse(String redirectTo) {
    }

    @RegisterForReflection
    public record CompanyOption(Long id, String name) {
    }

    @RegisterForReflection
    public record EntitlementOption(Long id, String name, String levelName) {
    }

    @RegisterForReflection
    public record CategoryOption(Long id, String name) {
    }

    @RegisterForReflection
    public record VersionOption(Long id, String name, String date) {
    }

    @RegisterForReflection
    public record UserReference(Long id, String username, String displayName, String fullName, String email,
            String type, String countryName, String timezoneName, String logoBase64, String detailPath,
            boolean active) {
    }

    @RegisterForReflection
    public record MessageEntry(Long id, String body, String dateLabel, String date, UserReference author,
            boolean isPublic, List<AttachmentEntry> attachments) {
    }

    @RegisterForReflection
    public record EventEntry(Long id, String action, String dateLabel, UserReference user) {
    }

    @RegisterForReflection
    public record AttachmentEntry(Long id, String name, String mimeType, String sizeLabel, String downloadPath) {
    }

    @RegisterForReflection
    public record SupportTicketDetailResponse(Long id, String name, String title, String displayStatus,
            int assignedCount, int openCount, Long companyId, String companyName, Long categoryId, String categoryName,
            Long companyEntitlementId, String entitlementName, String levelName, String externalIssueLink,
            Long affectsVersionId, Long resolvedVersionId, Integer rating, String ratingComment,
            List<VersionOption> versions, List<CategoryOption> categories, List<UserReference> supportUsers,
            List<UserReference> tamUsers, List<MessageEntry> messages, boolean ticketEntitlementExpired,
            String actionPath, String messageActionPath, String exportPath, List<String> statusOptions,
            List<UserReference> externalUsers, List<EventEntry> events, List<String> availabilityWarnings,
            List<TicketCustomFieldService.CustomFieldView> customFields, boolean editableCustomFields) {
    }
}
