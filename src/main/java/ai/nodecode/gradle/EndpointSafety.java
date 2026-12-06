package ai.nodecode.gradle;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Endpoint transport validation and secret redaction helpers.
 */
public final class EndpointSafety {

    private static final Pattern BEARER_PATTERN =
            Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._\\-+/=]{6,}");
    private static final Pattern KEY_PREFIX_PATTERN =
            Pattern.compile("\\b(sk-nc-|sk-|nc_)[A-Za-z0-9._\\-]{6,}");

    private EndpointSafety() {
    }

    /**
     * Validates that {@code baseUrl} uses {@code https://}, allowing {@code http://}
     * exclusively for loopback hosts ({@code localhost}, {@code 127.0.0.1}, {@code ::1})
     * used in local testing and local proxies.
     *
     * @param baseUrl raw endpoint URL
     * @return normalized URL without trailing slash
     */
    public static String validateBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("Nodecode baseUrl must not be blank.");
        }
        String trimmed = baseUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid Nodecode baseUrl: " + trimmed, e);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Nodecode baseUrl must include a host: " + trimmed);
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if ("https".equals(scheme)) {
            return stripTrailingSlash(trimmed);
        }
        if ("http".equals(scheme) && isLoopback(lowerHost)) {
            return stripTrailingSlash(trimmed);
        }
        throw new IllegalArgumentException(
                "Nodecode baseUrl must use https:// for remote endpoints (http:// is allowed only for localhost/127.0.0.1/::1): "
                        + trimmed
        );
    }

    /**
     * Masks API keys and Bearer tokens before writing diagnostic text to logs or exceptions.
     *
     * @param text raw message text
     * @return redacted message text
     */
    public static String redactSecrets(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String redacted = BEARER_PATTERN.matcher(text).replaceAll("$1[REDACTED]");
        return KEY_PREFIX_PATTERN.matcher(redacted).replaceAll("$1[REDACTED]");
    }

    private static boolean isLoopback(String host) {
        return "localhost".equals(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "[::1]".equals(host);
    }

    private static String stripTrailingSlash(String url) {
        String out = url;
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }
}
