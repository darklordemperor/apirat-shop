package com.apirat.shop.user.domain.model;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;

/** A browser that shows news while the website is closed. The keys are those the browser made, as Base64 for URLs. */
public record PushSubscription(
        UUID id, String keycloakSub, String endpoint, String browserKey, String authSecret, Language language) {

    /** Chrome and others, Firefox, Safari, and Edge. */
    private static final List<String> PUSH_SERVICES =
            List.of("fcm.googleapis.com", "push.services.mozilla.com", "push.apple.com", "notify.windows.com");

    /** This server sends requests there, so it must not be an address that somebody made up, such as one of our own. */
    public static boolean isPushService(String endpoint) {
        try {
            URI uri = new URI(endpoint);
            String host = uri.getHost();
            return "https".equals(uri.getScheme())
                    && host != null
                    && uri.getPort() == -1
                    && uri.getUserInfo() == null
                    && PUSH_SERVICES.stream().anyMatch(known -> host.equals(known) || host.endsWith("." + known));
        } catch (URISyntaxException ex) {
            return false;
        }
    }
}
