package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.PushSubscription;

public interface PushSender {

    /** Browsers want it before they subscribe. As Base64 for URLs. */
    String publicKey();

    /** False when these cannot be the keys of a browser. */
    boolean canEncryptFor(String browserKey, String authSecret);

    Result send(PushSubscription subscription, PushMessage message);

    /** {@code tag}: a message replaces an older one with the same. {@code url} is a path of the website. */
    record PushMessage(String title, String body, String url, String tag, String lang) {
    }

    enum Result {
        SENT,
        /** The browser does not want any more. */
        SUBSCRIPTION_ENDED,
        TRY_LATER,
        /** Trying again would not help. */
        REFUSED
    }
}
