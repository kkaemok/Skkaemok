package org.kkaemok.skkaemok.skin;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redacts skin URLs before they are stored, logged, shown or passed to events. A query, fragment
 * or user info can hold the token or signature of a private or expiring link, so only the
 * scheme, host, port and path are kept. The full URL is used only for the request itself.
 */
public final class SkinSources {
    private static final Pattern URL = Pattern.compile("(?i)\\b[a-z][a-z0-9+.-]*://[^\\s\"'<>()\\[\\]{}]+");

    private SkinSources() {}

    /** The URL without user info, query or fragment. Text that is not a URL is cut at ? or #. */
    public static String redactUrl(String url) {
        if (url == null) return null;
        String trimmed = url.trim();
        try {
            URI uri = new URI(trimmed);
            if (uri.getScheme() != null && uri.getRawAuthority() != null && !uri.isOpaque()) {
                String host = uri.getHost();
                String authority = host != null
                        ? host + (uri.getPort() >= 0 ? ":" + uri.getPort() : "")
                        : stripUserInfo(uri.getRawAuthority());
                String path = uri.getRawPath() == null ? "" : uri.getRawPath();
                return uri.getScheme() + "://" + authority + path;
            }
        } catch (URISyntaxException ignored) {
            // Not a parseable URI: fall back to cutting the query and fragment off.
        }
        return cut(trimmed);
    }

    /** Text such as a log line, error or skin source with every URL in it redacted. */
    public static String redactText(String text) {
        if (text == null || text.isEmpty()) return text;
        Matcher matcher = URL.matcher(text);
        if (!matcher.find()) return text;
        StringBuilder out = new StringBuilder(text.length());
        do {
            matcher.appendReplacement(out, Matcher.quoteReplacement(redactUrl(matcher.group())));
        } while (matcher.find());
        matcher.appendTail(out);
        return out.toString();
    }

    /** The recorded source of a skin made from a URL, such as {@code mineskin:url:https://host/a.png}. */
    public static String label(String prefix, String url) {
        return prefix + redactUrl(url);
    }

    private static String stripUserInfo(String authority) {
        int at = authority.lastIndexOf('@');
        return at < 0 ? authority : authority.substring(at + 1);
    }

    private static String cut(String text) {
        int end = text.length();
        for (char marker : new char[] {'?', '#'}) {
            int index = text.indexOf(marker);
            if (index >= 0) end = Math.min(end, index);
        }
        String head = text.substring(0, end);
        int scheme = head.indexOf("://");
        if (scheme < 0) return head;
        int hostStart = scheme + 3;
        int slash = head.indexOf('/', hostStart);
        int hostEnd = slash < 0 ? head.length() : slash;
        int at = head.lastIndexOf('@', hostEnd - 1);
        return at < hostStart ? head : head.substring(0, hostStart) + head.substring(at + 1);
    }
}
