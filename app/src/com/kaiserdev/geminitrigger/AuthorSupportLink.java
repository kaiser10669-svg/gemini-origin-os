package com.kaiserdev.geminitrigger;

import java.net.URI;
import java.net.URISyntaxException;

/** Only public recipient pages. Never append device, license or tracking parameters. */
final class AuthorSupportLink {
    private AuthorSupportLink() {}

    static String verifiedFormat(String value) {
        return verified(value, "pay.cloudtips.ru", "/p/[A-Za-z0-9_-]+/?");
    }

    static String verifiedDonationAlerts(String value) {
        return verified(value, "www.donationalerts.com", "/r/kaistudio");
    }

    private static String verified(String value, String host, String path) {
        if (value == null) return "";
        try {
            URI uri = new URI(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !host.equalsIgnoreCase(uri.getRawAuthority())
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getRawPath() == null
                    || !uri.getRawPath().matches(path)) return "";
            return uri.toASCIIString();
        } catch (URISyntaxException ignored) {
            return "";
        }
    }
}
