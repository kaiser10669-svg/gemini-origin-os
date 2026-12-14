package com.kaiserdev.geminitrigger;

import java.net.URI;
import java.net.URISyntaxException;

/** Public CloudTips recipient links only. An empty value keeps the feature hidden. */
final class AuthorSupportLink {
    private AuthorSupportLink() {}

    static String verifiedFormat(String value) {
        if (value == null) return "";
        try {
            URI uri = new URI(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"pay.cloudtips.ru".equalsIgnoreCase(uri.getRawAuthority())
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || uri.getRawPath() == null
                    || !uri.getRawPath().matches("/p/[A-Za-z0-9_-]+/?")) return "";
            return uri.toASCIIString();
        } catch (URISyntaxException ignored) {
            return "";
        }
    }
}
