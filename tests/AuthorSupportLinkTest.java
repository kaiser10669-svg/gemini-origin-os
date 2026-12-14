package com.kaiserdev.geminitrigger;

public final class AuthorSupportLinkTest {
    public static void main(String[] args) {
        String configured = "https://pay.cloudtips.ru/p/ab12cd34";
        require(configured.equals(AuthorSupportLink.verifiedFormat("  " + configured + "  ")), "Public recipient link");
        require((configured + "/").equals(AuthorSupportLink.verifiedFormat(configured + "/")), "Trailing slash");
        require(AuthorSupportLink.verifiedFormat(null).isEmpty(), "No recipient configured");
        for (String invalid : new String[]{
                "", "  ", "https://pay.cloudtips.ru", "https://lk.cloudtips.ru/",
                "http://pay.cloudtips.ru/p/ab12cd34", "javascript:alert(1)",
                "https://pay.cloudtips.ru.evil.example/p/ab12cd34",
                "https://pay.cloudtips.ru@evil.example/p/ab12cd34",
                "https://user:password@pay.cloudtips.ru/p/ab12cd34",
                "https://pay.cloudtips.ru:8080/p/ab12cd34",
                configured + "?support_id=KAI-TEST", configured + "#device",
                "https://pay.cloudtips.ru/p/../login", "https://pay.cloudtips.ru/p/%2e%2e",
                "https://pay.cloudtips.ru/p/ab12cd34/other", "not a URL"
        }) {
            require(AuthorSupportLink.verifiedFormat(invalid).isEmpty(), "Unsafe or incomplete recipient link accepted");
        }
        System.out.println("AuthorSupportLinkTest passed");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
