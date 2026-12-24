package com.apirat.shop.user.infrastructure.push;

import java.security.KeyPair;

public interface PushKeyStore {

    /** Stores the pair unless there is one already, and returns the one that is stored. */
    StoredKeys keepFirst(KeyPair candidate);

    record StoredKeys(byte[] privateKey, byte[] publicKey) {
    }
}
