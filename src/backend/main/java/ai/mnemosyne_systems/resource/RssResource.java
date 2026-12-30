/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.resource;

import ai.mnemosyne_systems.model.Message;
import ai.mnemosyne_systems.model.Ticket;
import ai.mnemosyne_systems.model.User;
import ai.mnemosyne_systems.util.AuthHelper;
import ai.mnemosyne_systems.util.CurrentUser;
import ai.mnemosyne_systems.util.TicketStatusSupport;
import io.quarkus.runtime.annotations.RegisterResourceBundle;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

@Path("/rss")
@Blocking
@RegisterResourceBundle(bundleName = "rss.Labels")
public class RssResource {

    @Inject
    CurrentUser currentUser;

    private static final DateTimeFormatter RFC_1123 = DateTimeFormatter.RFC_1123_DATE_TIME;

    @GET
    @Path("/support")
    @Produces("application/rss+xml")
    @RolesAllowed("support")
    public Response support(@Context UriInfo uriInfo) {
        User user = currentUser.get();
        List<Ticket> assigned = Ticket.find(
                "select distinct t from Ticket t join t.supportUsers u where u = ?1 and (t.status is null or lower(t.status) <> 'closed')",
                user).list();
        List<Ticket> open = Ticket.find("select distinct t from Ticket t where t.supportUsers is empty").list();
        LinkedHashMap<Long, Ticket> merged = new LinkedHashMap<>();
        addTickets(merged, assigned);
        addTickets(merged, open);
        String xml = buildFeed("Support tickets feed", "Assigned + Open tickets", merged.values(), uriInfo,
                "/support/tickets/", user);
        return Response.ok(xml).type("application/rss+xml; charset=UTF-8").build();
    }

    @GET
    @Path("/tam")
    @Produces("application/rss+xml")
    @RolesAllowed("tam")
    public Response tam(@Context UriInfo uriInfo) {
        User user = currentUser.get();
        List<Ticket> scoped = Ticket.list(
                "select distinct t from Ticket t left join t.tamUsers tu left join t.company c left join c.users cu where tu = ?1 or cu = ?1",
                user);
        LinkedHashMap<Long, Ticket> merged = new LinkedHashMap<>();
        for (Ticket ticket : scoped) {
            if (ticket == null || ticket.id == null) {
                continue;
            }
            boolean isClosed = "Closed".equalsIgnoreCase(ticket.status);
            if (isClosed) {
                continue;
            }
            merged.put(ticket.id, ticket);
        }
        String xml = buildFeed("TAM tickets feed", "Active + Open company tickets", merged.values(), uriInfo,
                "/user/tickets/", user);
        return Response.ok(xml).type("application/rss+xml; charset=UTF-8").build();
    }

    @GET
    @Path("/superuser")
    @Produces("application/rss+xml")
    @RolesAllowed("superuser")
    public Response superuser(@Context UriInfo uriInfo) {
        User user = currentUser.get();
        List<Ticket> scoped = SuperuserResource.loadScopedTickets(user);
        LinkedHashMap<Long, Ticket> merged = new LinkedHashMap<>();
        for (Ticket ticket : scoped) {
            if (ticket == null || ticket.id == null || "Closed".equalsIgnoreCase(ticket.status)) {
                continue;
            }
            merged.put(ticket.id, ticket);
        }
        String xml = buildFeed("Superuser tickets feed", "Active + Open company tickets", merged.values(), uriInfo,
                "/superuser/tickets/", user);
        return Response.ok(xml).type("application/rss+xml; charset=UTF-8").build();
    }

    private String buildFeed(String title, String description, Collection<Ticket> tickets, UriInfo uriInfo,
            String ticketPath, User viewer) {
        ResourceBundle labels = labels(viewer);
        List<Ticket> ticketList = tickets == null ? List.of() : new ArrayList<>(tickets);
        Map<Long, Message> latestMessages = loadLatestMessages(ticketList, viewer);
        ticketList.sort((a, b) -> latestMessageDate(latestMessages, b).compareTo(latestMessageDate(latestMessages, a)));
        String channelLink = uriInfo.getBaseUri().toString();
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        xml.append("<rss version=\"2.0\"><channel>");
        xml.append("<title>").append(xmlEscape(localizedLabel(title, labels))).append("</title>");
        xml.append("<link>").append(xmlEscape(channelLink)).append("</link>");
        xml.append("<description>").append(xmlEscape(localizedLabel(description, labels))).append("</description>");
        xml.append("<language>").append(xmlEscape(labels.getString("language"))).append("</language>");
        for (Ticket ticket : ticketList) {
            if (ticket == null || ticket.id == null) {
                continue;
            }
            Message latest = latestMessages.get(ticket.id);
            String link = uriInfo.getBaseUriBuilder().path(ticketPath + ticket.id).build().toString();
            String companyName = ticket.company == null ? "" : ticket.company.name;
            String status = localizedLabel(TicketStatusSupport.forViewer(ticket.status, viewer), labels);
            String summary = labels.getString("Status") + ": " + (status == null ? "" : status)
                    + (companyName.isBlank() ? "" : " | " + labels.getString("Company") + ": " + companyName)
                    + (latest == null || latest.body == null || latest.body.isBlank() ? ""
                            : " | " + labels.getString("Last message") + ": " + latest.body.replace('\n', ' '));
            xml.append("<item>");
            xml.append("<title>").append(xmlEscape(ticket.name)).append("</title>");
            xml.append("<link>").append(xmlEscape(link)).append("</link>");
            xml.append("<guid>").append(xmlEscape(link)).append("</guid>");
            xml.append("<description>").append(xmlEscape(summary)).append("</description>");
            if (latest != null && latest.date != null) {
                xml.append("<pubDate>").append(xmlEscape(latest.date.atZone(ZoneId.systemDefault()).format(RFC_1123)))
                        .append("</pubDate>");
            }
            xml.append("</item>");
        }
        xml.append("</channel></rss>");
        return xml.toString();
    }

    private Map<Long, Message> loadLatestMessages(List<Ticket> tickets, User viewer) {
        Set<Long> ticketIds = new LinkedHashSet<>();
        for (Ticket ticket : tickets) {
            if (ticket != null && ticket.id != null) {
                ticketIds.add(ticket.id);
            }
        }
        if (ticketIds.isEmpty()) {
            return Map.of();
        }
        List<Message> messages = MessageVisibilitySupport
                .filterVisibleMessages(Message.find("ticket.id in ?1 order by date desc", ticketIds).list(), viewer);
        Map<Long, Message> latest = new LinkedHashMap<>();
        for (Message message : messages) {
            if (message == null || message.ticket == null || message.ticket.id == null) {
                continue;
            }
            latest.putIfAbsent(message.ticket.id, message);
        }
        return latest;
    }

    private void addTickets(Map<Long, Ticket> merged, List<Ticket> tickets) {
        if (tickets == null) {
            return;
        }
        for (Ticket ticket : tickets) {
            if (ticket != null && ticket.id != null) {
                merged.putIfAbsent(ticket.id, ticket);
            }
        }
    }

    private java.time.LocalDateTime latestMessageDate(Map<Long, Message> latestMessages, Ticket ticket) {
        if (ticket == null || ticket.id == null) {
            return java.time.LocalDateTime.MIN;
        }
        Message latest = latestMessages.get(ticket.id);
        if (latest == null || latest.date == null) {
            return java.time.LocalDateTime.MIN;
        }
        return latest.date;
    }

    private ResourceBundle labels(User viewer) {
        Locale locale = viewer != null && "de".equals(viewer.preferredLanguage) ? Locale.GERMAN : Locale.ROOT;
        return ResourceBundle.getBundle("rss.Labels", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    private String localizedLabel(String key, ResourceBundle labels) {
        return key != null && labels.containsKey(key) ? labels.getString(key) : key;
    }

    private String xmlEscape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
