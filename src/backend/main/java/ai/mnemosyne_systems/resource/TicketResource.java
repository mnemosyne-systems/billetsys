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
import ai.mnemosyne_systems.service.EventService;
import ai.mnemosyne_systems.service.PdfService;
import ai.mnemosyne_systems.service.TicketEmailService;
import ai.mnemosyne_systems.service.TicketBootstrapService;
import ai.mnemosyne_systems.service.TicketCustomFieldService;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.CurrentUser;
import ai.mnemosyne_systems.util.ExternalUrlSupport;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;

import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Path("/tickets")
@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
@Produces(MediaType.TEXT_HTML)
@Blocking
@RolesAllowed({ "admin", "support", "superuser", "tam", "user" })
public class TicketResource {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMMM d yyyy, h.mma",
            Locale.ENGLISH);

    private static final int MAX_PREVIEW_REDIRECTS = 5;

    // Not static: a static HttpClient would be built into the native image heap, which native-image rejects
    private final HttpClient httpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10)).build();

    @Inject
    CurrentUser currentUser;

    @Inject
    SupportResource supportResource;

    @Inject
    UserResource userResource;

    @Inject
    SuperuserResource superuserResource;

    @Inject
    TicketEmailService ticketEmailService;

    @Inject
    TicketBootstrapService ticketBootstrapService;

    @Inject
    TicketCustomFieldService ticketCustomFieldService;

    @Inject
    PdfService pdfService;

    @Inject
    EventService eventService;

    @GET
    @RolesAllowed("support")
    public Response list() {
        return Response.seeOther(URI.create("/tickets")).build();
    }

    @GET
    @Path("/new")
    @RolesAllowed("support")
    public Response createForm() {
        return Response.seeOther(URI.create("/tickets/new")).build();
    }

    @GET
    @Path("/{id}/edit")
    @RolesAllowed("support")
    public Response editForm(@PathParam("id") Long id) {
        Ticket ticket = Ticket.find(
                "select t from Ticket t left join fetch t.companyEntitlement ce left join fetch ce.entitlement left join fetch ce.supportLevel where t.id = ?1",
                id).firstResult();
        if (ticket == null) {
            throw new NotFoundException();
        }
        return Response.seeOther(URI.create("/tickets/" + id + "/edit")).build();
    }

    @GET
    @Path("/{id}")
    public Object viewTicket(@PathParam("id") Long id) {
        User user = currentUser.get();
        if (AuthHelper.isSupport(user)) {
            return supportResource.ticketDetail(id);
        }
        if (AuthHelper.isSuperuser(user)) {
            return superuserResource.ticketDetail(id);
        }
        if (AuthHelper.isUser(user)) {
            return userResource.ticketDetail(id);
        }
        return Response.seeOther(URI.create("/")).build();
    }

    @GET
    @Path("/alarm/status")
    @Produces(MediaType.TEXT_PLAIN)
    public Response alarmStatus() {
        User user = currentUser.get();
        boolean alarm = hasAlarm(user);
        return Response.ok(Boolean.toString(alarm)).build();
    }

    @GET
    @Path("/external-preview")
    @RolesAllowed("support")
    public Response externalPreview(@QueryParam("url") String url) {
        URI previewUri = ExternalUrlSupport.validatePreviewUri(url);
        String html = fetchExternalPreviewHtml(previewUri);
        return Response.ok(html).type(MediaType.TEXT_HTML + ";charset=UTF-8")
                .header("X-Content-Type-Options", "nosniff").header("Content-Security-Policy", "sandbox").build();
    }

    @POST
    @Transactional
    @RolesAllowed("support")
    public Response create(@HeaderParam("X-Billetsys-Client") String client, @FormParam("status") String status,
            @FormParam("title") String title, @FormParam("companyId") Long companyId,
            @FormParam("companyEntitlementId") Long companyEntitlementId, @FormParam("categoryId") Long categoryId,
            @FormParam("customFields") String customFields) {
        User user = currentUser.get();
        String normalizedTitle = Ticket.normalizeTitle(title);
        if (status == null || status.isBlank()) {
            throw new BadRequestException("Status is required");
        }
        if (normalizedTitle == null) {
            throw new BadRequestException("Title is required");
        }
        if (companyId == null) {
            throw new BadRequestException("Company is required");
        }
        if (companyEntitlementId == null) {
            throw new BadRequestException("Entitlement is required");
        }
        Company company = Company.findById(companyId);
        if (company == null) {
            throw new NotFoundException();
        }
        CompanyEntitlement entitlement = CompanyEntitlement
                .find("company = ?1 and id = ?2", company, companyEntitlementId).firstResult();
        if (entitlement == null) {
            throw new BadRequestException("Entitlement is required");
        }
        Category category = categoryId != null ? Category.findById(categoryId) : Category.findDefault();
        Ticket ticket = new Ticket();
        ticket.name = Ticket.nextName(company);
        ticket.title = normalizedTitle;
        ticket.status = status;
        ticket.company = company;
        ticket.requester = user;
        ticket.companyEntitlement = entitlement;
        ticket.affectsVersion = ticketBootstrapService.defaultAffectsVersion(entitlement);
        ticket.category = category;
        ticket.persist();
        ticketCustomFieldService.saveValues(ticket, customFields, true);
        eventService.saveTicketEvent(ticket, user);
        return ReactRedirectSupport.redirect(client, "/tickets");
    }

    @POST
    @Path("/{id}")
    @Transactional
    @RolesAllowed("support")
    public Response update(@PathParam("id") Long id, @HeaderParam("X-Billetsys-Client") String client,
            @FormParam("status") String status, @FormParam("companyId") Long companyId,
            @FormParam("companyEntitlementId") Long companyEntitlementId, @FormParam("categoryId") Long categoryId,
            @FormParam("externalIssueLink") String externalIssueLink,
            @FormParam("affectsVersionId") Long affectsVersionId,
            @FormParam("resolvedVersionId") Long resolvedVersionId, @FormParam("customFields") String customFields) {
        User user = currentUser.get();
        Ticket ticket = Ticket.findById(id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        if (status == null || status.isBlank()) {
            throw new BadRequestException("Status is required");
        }
        if (companyId == null) {
            throw new BadRequestException("Company is required");
        }
        if (companyEntitlementId == null) {
            throw new BadRequestException("Entitlement is required");
        }
        Company company = Company.findById(companyId);
        if (company == null) {
            throw new NotFoundException();
        }
        CompanyEntitlement entitlement = CompanyEntitlement
                .find("company = ?1 and id = ?2", company, companyEntitlementId).firstResult();
        if (entitlement == null) {
            throw new BadRequestException("Entitlement is required");
        }
        ticketCustomFieldService.saveValues(ticket, customFields, false, status);
        String previousStatus = ticketEmailService.computeEffectiveStatus(ticket, ticket.status);
        if (sameStatus(status, "Resolved") || sameStatus(status, "Closed")) {
            if (ticket.resolvedAt == null) {
                ticket.resolvedAt = java.time.LocalDateTime.now();
            }
        } else {
            ticket.resolvedAt = null;
        }

        ticket.status = status;
        ticket.company = company;
        ticket.companyEntitlement = entitlement;
        ticket.affectsVersion = resolveVersion(entitlement, affectsVersionId, "Affects", true);
        ticket.resolvedVersion = resolveVersion(entitlement, resolvedVersionId, "Resolved", false);
        ticket.category = categoryId != null ? Category.findById(categoryId) : null;
        ticket.externalIssueLink = ExternalUrlSupport.normalizeExternalIssueLink(externalIssueLink);

        if (!sameStatus(previousStatus, ticket.status)) {
            ticketEmailService.notifyStatusChange(ticket, previousStatus, user);
        }
        eventService.saveTicketEvent(ticket, user);
        return ReactRedirectSupport.redirect(client, "/tickets");
    }

    @POST
    @Path("/{id}/delete")
    @Transactional
    @RolesAllowed("support")
    public Response delete(@HeaderParam("X-Billetsys-Client") String client, @PathParam("id") Long id) {
        User user = currentUser.get();
        Ticket ticket = Ticket.findById(id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        eventService.recordTicketDeleted(ticket, user);
        ticket.delete();
        return ReactRedirectSupport.redirect(client, "/tickets");
    }

    @GET
    @Path("/company/{id}/entitlements")
    @RolesAllowed("support")
    public Response companyEntitlements(@PathParam("id") Long id) {
        Company company = Company.findById(id);
        if (company == null) {
            throw new NotFoundException();
        }
        return Response.seeOther(URI.create("/tickets/new?companyId=" + company.id)).build();
    }

    private Version resolveVersion(CompanyEntitlement companyEntitlement, Long versionId, String label,
            boolean required) {
        if (versionId == null) {
            if (required && !ticketBootstrapService.availableVersions(companyEntitlement).isEmpty()) {
                throw new BadRequestException(label + " version is required");
            }
            return null;
        }
        if (companyEntitlement == null || companyEntitlement.entitlement == null) {
            throw new BadRequestException(label + " version is invalid");
        }
        Version version = Version.find("id = ?1 and entitlement = ?2", versionId, companyEntitlement.entitlement)
                .firstResult();
        if (version == null) {
            throw new BadRequestException(label + " version is invalid");
        }
        return version;
    }

    @GET
    @Path("/export/{id}")
    @Produces("application/pdf")
    public Response exportTicketToPdf(@PathParam("id") Long id, @QueryParam("dir") String dir) {
        User user = currentUser.get();
        if (!AuthHelper.isSupport(user) && !AuthHelper.isUser(user) && !AuthHelper.isSuperuser(user)) {
            throw new WebApplicationException(Response.seeOther(URI.create("/")).build());
        }
        Ticket ticket = Ticket.findById(id);
        if (ticket == null) {
            throw new NotFoundException();
        }
        if (!MessageVisibilitySupport.canAccessTicket(user, ticket)) {
            throw new WebApplicationException(Response.seeOther(URI.create("/")).build());
        }
        String messageSortDirection = "asc".equals(dir) ? "asc" : "desc";
        byte[] ticketPdf = pdfService.generateTicketPdf(ticket,
                MessageVisibilitySupport.loadMessagesForViewer(ticket, user), messageSortDirection, user);
        return Response.ok(ticketPdf).header("Content-Disposition", "attachment; filename=\"" + ticket.name + ".pdf\"")
                .build();
    }

    private String fetchExternalPreviewHtml(URI previewUri) {
        URI currentUri = previewUri;
        try {
            for (int redirects = 0; redirects <= MAX_PREVIEW_REDIRECTS; redirects++) {
                ExternalUrlSupport.validatePreviewUri(currentUri);
                HttpRequest request = HttpRequest.newBuilder(currentUri).timeout(Duration.ofSeconds(15))
                        .header("User-Agent", "billetsys-preview").GET().build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status >= 300 && status < 400) {
                    String location = response.headers().firstValue("Location").orElse(null);
                    if (location == null || location.isBlank()) {
                        return previewErrorHtml(previewUri, "Unable to load page (" + status + ").");
                    }
                    URI nextUri = currentUri.resolve(location.trim());
                    ExternalUrlSupport.validatePreviewUri(nextUri);
                    currentUri = nextUri;
                    continue;
                }
                if (status >= 400) {
                    return previewErrorHtml(previewUri, "Unable to load page (" + status + ").");
                }
                return wrapPreviewHtml(currentUri, response.body());
            }
            return previewErrorHtml(previewUri, "Too many redirects.");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return previewErrorHtml(previewUri, "Unable to load page: " + e.getMessage());
        }
    }

    private String wrapPreviewHtml(URI previewUri, String body) {
        String escapedUrl = escapeHtml(previewUri.toString());
        String baseHref = escapeHtml(previewUri.resolve("/").toString());
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>" + escapedUrl + "</title><base href=\""
                + baseHref + "\"></head><body>" + body + "</body></html>";
    }

    private String previewErrorHtml(URI previewUri, String message) {
        String escapedUrl = escapeHtml(previewUri.toString());
        String escapedMessage = escapeHtml(message);
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>" + escapedUrl
                + "</title><style>body{font-family:Arial,sans-serif;margin:0;padding:16px;color:#1a1a1a;}a{color:#b00020;}pre{white-space:pre-wrap;}</style></head><body><h1>"
                + escapedUrl + "</h1><p>" + escapedMessage + "</p><p><a href=\"" + escapedUrl
                + "\" target=\"_blank\" rel=\"noopener\">Open in new tab</a></p></body></html>";
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String externalPreviewUrl(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return "/tickets/external-preview?url=" + URLEncoder.encode(url.trim(), StandardCharsets.UTF_8);
    }

    private boolean hasAlarm(User user) {
        if (user == null) {
            return false;
        }
        List<Ticket> tickets = ticketsForAlarm(user);
        if (tickets.isEmpty()) {
            return false;
        }
        Map<Long, LocalDateTime> latestMessageDates = latestMessageDates(tickets, user);
        LocalDateTime now = LocalDateTime.now();
        for (Ticket ticket : tickets) {
            if (ticket == null || ticket.id == null || ticket.companyEntitlement == null
                    || ticket.companyEntitlement.supportLevel == null) {
                continue;
            }
            LocalDateTime created = latestMessageDates.get(ticket.id);
            if (created == null) {
                continue;
            }
            long minutes = Duration.between(created, now).toMinutes();
            if (minutes < 0) {
                minutes = 0;
            }
            Integer levelValue = ticket.companyEntitlement.supportLevel.level;
            String color = ticket.companyEntitlement.supportLevel.color;
            if (levelValue == null || color == null || color.isBlank()) {
                continue;
            }
            if (minutes >= levelValue.longValue() && !"white".equalsIgnoreCase(color.trim())) {
                return true;
            }
        }
        return false;
    }

    private List<Ticket> ticketsForAlarm(User user) {
        if (AuthHelper.isSupport(user)) {
            List<Ticket> assigned = Ticket.find(
                    "select distinct t from Ticket t join t.supportUsers u where u = ?1 and (t.status is null or lower(t.status) <> 'closed')",
                    user).list();
            List<Ticket> open = Ticket.find(
                    "select distinct t from Ticket t where t.supportUsers is empty and (t.status is null or lower(t.status) <> 'closed')")
                    .list();
            return combineTickets(assigned, open);
        }
        if (User.TYPE_TAM.equalsIgnoreCase(user.type)) {
            return Ticket.find(
                    "select distinct t from Ticket t left join t.tamUsers tu left join t.company c left join c.users cu where (tu = ?1 or cu = ?1) and (t.status is null or lower(t.status) <> 'closed')",
                    user).list();
        }
        if (User.TYPE_SUPERUSER.equalsIgnoreCase(user.type)) {
            return Ticket.find(
                    "select distinct t from Ticket t join t.company c join c.users u where u = ?1 and (t.status is null or lower(t.status) <> 'closed')",
                    user).list();
        }
        if (User.TYPE_USER.equalsIgnoreCase(user.type)) {
            return Ticket.find("requester = ?1 and (status is null or lower(status) <> 'closed')", user).list();
        }
        return List.of();
    }

    private List<Ticket> combineTickets(List<Ticket> first, List<Ticket> second) {
        List<Ticket> combined = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Ticket ticket : first) {
            if (ticket != null && ticket.id != null && seen.add(ticket.id)) {
                combined.add(ticket);
            }
        }
        for (Ticket ticket : second) {
            if (ticket != null && ticket.id != null && seen.add(ticket.id)) {
                combined.add(ticket);
            }
        }
        return combined;
    }

    private Map<Long, LocalDateTime> latestMessageDates(List<Ticket> tickets, User viewer) {
        Set<Long> ticketIds = new HashSet<>();
        for (Ticket ticket : tickets) {
            if (ticket != null && ticket.id != null) {
                ticketIds.add(ticket.id);
            }
        }
        Map<Long, LocalDateTime> result = new LinkedHashMap<>();
        if (ticketIds.isEmpty()) {
            return result;
        }
        List<Message> messages = Message.find("order by date desc").list();
        for (Message message : messages) {
            if (message.ticket == null || message.ticket.id == null || !message.isPublic
                    || !ticketIds.contains(message.ticket.id)) {
                continue;
            }
            result.putIfAbsent(message.ticket.id, message.date);
            if (result.size() == ticketIds.size()) {
                break;
            }
        }
        return result;
    }

    private String formatDate(LocalDateTime date) {
        String formatted = DATE_FORMATTER.format(date);
        return formatted.replace("AM", "am").replace("PM", "pm");
    }

    private boolean sameStatus(String left, String right) {
        String normalizedLeft = left == null ? "" : left.trim();
        String normalizedRight = right == null ? "" : right.trim();
        return normalizedLeft.equalsIgnoreCase(normalizedRight);
    }
}
