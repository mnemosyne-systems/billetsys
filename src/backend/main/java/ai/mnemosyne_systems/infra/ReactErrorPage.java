/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.infra;

import jakarta.ws.rs.core.MediaType;
import io.quarkus.runtime.annotations.RegisterResourceBundle;
import java.util.Locale;
import java.util.ResourceBundle;
import jakarta.ws.rs.core.Response;

@RegisterResourceBundle(bundleName = "errors.Pages")
public final class ReactErrorPage {

    private ReactErrorPage() {
    }

    public static Response notFound() {
        return notFound(Locale.ROOT);
    }

    public static Response notFound(Locale locale) {
        ResourceBundle labels = labels(locale);
        return response(Response.Status.NOT_FOUND, "/not-found", labels.getString("notFoundTitle"),
                labels.getString("notFoundMessage"), false, labels);
    }

    public static Response internalServerError() {
        return internalServerError(Locale.ROOT);
    }

    public static Response internalServerError(Locale locale) {
        ResourceBundle labels = labels(locale);
        return response(Response.Status.INTERNAL_SERVER_ERROR, "/error", labels.getString("errorTitle"),
                labels.getString("errorMessage"), true, labels);
    }

    private static ResourceBundle labels(Locale locale) {
        return ResourceBundle.getBundle("errors.Pages", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    private static Response response(Response.Status status, String target, String title, String message,
            boolean autoRedirect, ResourceBundle labels) {
        String safeTarget = escape(target);
        String safeTitle = escape(title);
        String safeMessage = escape(message);
        String redirectMarkup = autoRedirect ? """
                  <meta http-equiv="refresh" content="0;url=%s">
                  <script>
                    window.location.replace('%s');
                  </script>
                """.formatted(safeTarget, safeTarget) : "";
        String fallbackCopy = labels.getString(autoRedirect ? "openApp" : "tryRoute");
        String html = """
                <!doctype html>
                <html lang="%s">
                  <head>
                    <meta charset="utf-8">
                    <title>%s</title>
                %s
                    <style>
                      body { font-family: system-ui, sans-serif; margin: 0; background: #0f172a; color: #e2e8f0; }
                      main { max-width: 40rem; margin: 10vh auto; padding: 2rem; }
                      a { color: #93c5fd; }
                    </style>
                  </head>
                  <body>
                    <main>
                      <h1>%s</h1>
                      <p>%s</p>
                      <p>%s <a href="%s">%s</a>.</p>
                    </main>
                  </body>
                </html>
                """.formatted(labels.getString("language"), safeTitle, redirectMarkup, safeTitle, safeMessage,
                escape(labels.getString("fallbackPrefix")), safeTarget, escape(fallbackCopy));
        return Response.status(status).type(MediaType.TEXT_HTML + ";charset=UTF-8").entity(html).build();
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
