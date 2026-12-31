/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.util;

import jakarta.ws.rs.BadRequestException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Shared validation helpers for external issue URLs and server-side preview targets.
 */
public final class ExternalUrlSupport {

    private ExternalUrlSupport() {
    }

    public static String normalizeExternalIssueLink(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        URI uri = parseHttpUri(trimmed, "External issue link must use http:// or https://");
        if (uri == null) {
            throw new BadRequestException("External issue link must use http:// or https://");
        }
        return trimmed;
    }

    public static URI validatePreviewUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BadRequestException("URL is required");
        }
        URI uri = parseHttpUri(rawUrl.trim(), "URL is invalid");
        ensurePublicHost(uri.getHost());
        return uri;
    }

    public static void validatePreviewUri(URI uri) {
        if (!isValidHttpUri(uri)) {
            throw new BadRequestException("URL is invalid");
        }
        ensurePublicHost(uri.getHost());
    }

    private static URI parseHttpUri(String candidate, String errorMessage) {
        URI uri;
        try {
            uri = URI.create(candidate);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(errorMessage);
        }
        if (!isValidHttpUri(uri)) {
            throw new BadRequestException(errorMessage);
        }
        return uri;
    }

    private static boolean isValidHttpUri(URI uri) {
        if (uri == null) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            return false;
        }
        String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(normalizedScheme) && !"https".equals(normalizedScheme)) {
            return false;
        }
        if (uri.getRawUserInfo() != null) {
            return false;
        }
        String host = uri.getHost();
        return host != null && !host.isBlank();
    }

    private static void ensurePublicHost(String host) {
        String normalizedHost = host == null ? "" : host.trim();
        if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]") && normalizedHost.length() > 2) {
            normalizedHost = normalizedHost.substring(1, normalizedHost.length() - 1);
        }
        if (normalizedHost.isEmpty()) {
            throw new BadRequestException("URL is invalid");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(normalizedHost);
        } catch (UnknownHostException ex) {
            // Unreachable or offline hosts fall through so the preview fetcher returns its standard error page.
            return;
        }
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                throw new BadRequestException("URL host is not allowed");
            }
        }
    }

    static boolean isBlockedAddress(InetAddress address) {
        if (address == null || address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            if (first == 0 || (first == 100 && second >= 64 && second <= 127) || (first == 169 && second == 254)) {
                return true;
            }
        } else if (bytes.length == 16) {
            if ((bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
        }
        return false;
    }
}
