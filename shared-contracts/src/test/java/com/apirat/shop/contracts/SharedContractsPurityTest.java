package com.apirat.shop.contracts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.apirat.shop.contracts.auth.AuthSessionResponse;
import com.apirat.shop.contracts.security.ShopRole;
import org.junit.jupiter.api.Test;

class SharedContractsPurityTest {

    @Test
    void shopRoleFormatsSpringAuthorityPrefix() {
        assertEquals("ROLE_CUSTOMER", ShopRole.CUSTOMER.asAuthority());
        assertEquals("ROLE_SELLER", ShopRole.SELLER.asAuthority());
        assertEquals("ROLE_ADMIN", ShopRole.ADMIN.asAuthority());
    }

    @Test
    void anonymousSessionNeverExposesUser() {
        AuthSessionResponse session = AuthSessionResponse.anonymous();
        assertFalse(session.authenticated());
    }
}
