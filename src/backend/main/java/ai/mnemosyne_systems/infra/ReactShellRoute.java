/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 * PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 * OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import io.quarkus.runtime.LaunchMode;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Serves the React shell for browser navigation requests without relying on the servlet stack. Serving the shell
 * through a Vert.x route keeps Quinoa's production static resources reachable; the Undertow extension shadows them.
 */
@ApplicationScoped
public class ReactShellRoute {

    private static final int ROUTE_ORDER = 1000;
    private static final String INDEX_RESOURCE = "META-INF/resources/index.html";

    private static final List<Pattern> SPA_PATHS = List.of(Pattern.compile("^/$"), Pattern.compile("^/login$"),
            Pattern.compile(
                    "^/(error|not-found|profile|reports|owner|users|companies|articles|categories|entitlements|levels)$"),
            Pattern.compile("^/profile/password$"), Pattern.compile("^/owner/edit$"), Pattern.compile("^/users/new$"),
            Pattern.compile("^/users/[^/]+(?:/edit)?$"), Pattern.compile("^/tickets(?:$|/new$|/import$|/[^/]+/edit$)"),
            Pattern.compile("^/attachments/[^/]+$"), Pattern.compile("^/companies(?:$|/new$|/[^/]+(?:/edit)?$)"),
            Pattern.compile("^/articles(?:$|/new$|/[^/]+(?:/edit)?$)"),
            Pattern.compile("^/categories(?:$|/new$|/[^/]+(?:/edit)?$)"),
            Pattern.compile("^/custom-fields(?:$|/new$|/[^/]+/edit$)"),
            Pattern.compile("^/entitlements(?:$|/new$|/[^/]+(?:/edit)?$)"),
            Pattern.compile("^/levels(?:$|/new$|/[^/]+(?:/edit)?$)"),
            Pattern.compile("^/support/tickets(?:$|/open$|/closed$|/new$|/[^/]+$)"),
            Pattern.compile("^/support/users(?:$|/new$)"),
            Pattern.compile("^/support/(support-users|tam-users|superuser-users|user-profiles|companies)/[^/]+$"),
            Pattern.compile("^/tam/users(?:$|/new$)"),
            Pattern.compile("^/user/tickets(?:$|/open$|/closed$|/new$|/[^/]+$)"),
            Pattern.compile("^/user/(support-users|tam-users|superuser-users|user-profiles|companies)/[^/]+$"),
            Pattern.compile("^/superuser/tickets(?:$|/open$|/closed$|/new$|/[^/]+$)"),
            Pattern.compile("^/superuser/users(?:$|/new$)"),
            Pattern.compile("^/superuser/(support-users|superuser-users|user-profiles|companies)/[^/]+$"),
            Pattern.compile("^/forgot-password$"), Pattern.compile("^/reset-password$"),
            Pattern.compile("^/manual(?:$|/[^/]+$)"));

    void register(@Observes Router router) {
        router.route().order(ROUTE_ORDER).handler(this::handle);
    }

    private void handle(RoutingContext context) {
        if (context.request().method() != HttpMethod.GET) {
            context.next();
            return;
        }
        String path = context.normalizedPath();
        if (shouldCanonicalizeAppShell(context, path)) {
            context.response().setStatusCode(302).putHeader("Cache-Control", "no-store")
                    .putHeader("Location", canonicalAppLocation(context, path)).end();
            return;
        }
        if (shouldServeReactShell(context, path)) {
            serveReactShell(context);
            return;
        }
        context.next();
    }

    private boolean shouldServeReactShell(RoutingContext context, String path) {
        String accept = context.request().getHeader("Accept");
        if (!acceptsReactShell(accept, path)) {
            return false;
        }
        return SPA_PATHS.stream().anyMatch(pattern -> pattern.matcher(path).matches());
    }

    private boolean acceptsReactShell(String accept, String path) {
        if (accept != null && (accept.contains("text/html") || accept.contains("application/xhtml+xml"))) {
            return true;
        }
        return LaunchMode.current() == LaunchMode.DEVELOPMENT && (accept == null || accept.contains("*/*"))
                && !isLegacyBaseRoute(path);
    }

    private boolean isLegacyBaseRoute(String path) {
        return switch (path) {
            case "/", "/login", "/error", "/not-found", "/profile", "/reports", "/owner", "/users", "/companies",
                    "/articles", "/categories", "/custom-fields", "/entitlements", "/levels", "/support/tickets",
                    "/support/users", "/tam/users", "/user/tickets", "/superuser/tickets", "/superuser/users" -> true;
            default -> false;
        };
    }

    private boolean shouldCanonicalizeAppShell(RoutingContext context, String path) {
        if (!path.equals("/app") && !path.equals("/app/") && !path.startsWith("/app/")) {
            return false;
        }
        if (path.startsWith("/app/assets/") || path.startsWith("/app/node_modules/") || path.startsWith("/app/@vite/")
                || path.startsWith("/app/src/")) {
            return false;
        }
        String accept = context.request().getHeader("Accept");
        return accept != null && (accept.contains("text/html") || accept.contains("application/xhtml+xml"));
    }

    private String canonicalAppLocation(RoutingContext context, String path) {
        String query = context.request().query();
        StringBuilder location = new StringBuilder();
        if (!path.equals("/app") && !path.equals("/app/")) {
            location.append(path.substring("/app".length()));
        } else {
            location.append('/');
        }
        if (query != null && !query.isBlank()) {
            location.append('?').append(query);
        }
        return location.toString();
    }

    private void serveReactShell(RoutingContext context) {
        byte[] shell = readIndexHtml();
        if (shell == null) {
            // Development mode serves the index page through the Quinoa dev server.
            context.response().putHeader("Cache-Control", "no-store");
            context.reroute("/index.html");
            return;
        }
        context.response().putHeader("Cache-Control", "no-store").putHeader("Content-Type", "text/html;charset=UTF-8")
                .end(Buffer.buffer(shell));
    }

    private byte[] readIndexHtml() {
        ClassLoader classLoader = ReactShellRoute.class.getClassLoader();
        try (InputStream stream = classLoader.getResourceAsStream(INDEX_RESOURCE)) {
            return stream == null ? null : stream.readAllBytes();
        } catch (IOException ex) {
            return null;
        }
    }
}
