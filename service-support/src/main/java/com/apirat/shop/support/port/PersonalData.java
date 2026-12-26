package com.apirat.shop.support.port;

/** What a service knows about one person. */
public interface PersonalData {

    /** Everything as a JSON object, for the person to keep. */
    String export(String keycloakSub);

    /**
     * Deletes it, or removes the person from what others still need. Runs in the transaction of the caller. Repeating
     * it changes nothing.
     */
    void erase(String keycloakSub);
}
