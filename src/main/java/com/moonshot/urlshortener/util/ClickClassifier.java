package com.moonshot.urlshortener.util;

import java.net.URI;
import java.util.Locale;

/**
 * Reduces a raw User-Agent / Referer to the coarse classes the activity view
 * charts. Deliberately heuristic and dependency-free: the goal is a readable
 * breakdown ("mobile / Safari"), not device fingerprinting.
 */
public final class ClickClassifier {

    private ClickClassifier() {
    }

    public static String device(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("bot") || ua.contains("crawl") || ua.contains("spider")
                || ua.contains("curl/") || ua.contains("wget/") || ua.contains("python-requests")
                || ua.contains("slurp") || ua.contains("facebookexternalhit")) {
            return "bot";
        }
        if (ua.contains("ipad") || ua.contains("tablet") || (ua.contains("android") && !ua.contains("mobile"))) {
            return "tablet";
        }
        if (ua.contains("mobi") || ua.contains("iphone") || ua.contains("android")) {
            return "mobile";
        }
        return "desktop";
    }

    public static String browser(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "Unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        // Order matters: Edge and Opera also advertise "chrome", Chrome advertises "safari".
        if (ua.contains("edg/") || ua.contains("edga/") || ua.contains("edgios/")) {
            return "Edge";
        }
        if (ua.contains("opr/") || ua.contains("opera")) {
            return "Opera";
        }
        if (ua.contains("samsungbrowser/")) {
            return "Samsung Internet";
        }
        if (ua.contains("firefox/") || ua.contains("fxios/")) {
            return "Firefox";
        }
        if (ua.contains("chrome/") || ua.contains("crios/") || ua.contains("chromium/")) {
            return "Chrome";
        }
        if (ua.contains("safari/")) {
            return "Safari";
        }
        if (ua.contains("curl/") || ua.contains("wget/") || ua.contains("python-requests")) {
            return "Script";
        }
        return "Other";
    }

    /** @return the referrer's host without a leading "www.", or {@code null} for a direct visit. */
    public static String referrerHost(String referer) {
        if (referer == null || referer.isBlank()) {
            return null;
        }
        try {
            String host = URI.create(referer.trim()).getHost();
            if (host == null || host.isBlank()) {
                return null;
            }
            host = host.toLowerCase(Locale.ROOT);
            if (host.startsWith("www.")) {
                host = host.substring(4);
            }
            return host.length() > 255 ? host.substring(0, 255) : host;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
