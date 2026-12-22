package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Membership;
import java.util.Optional;

public interface MembershipClient {

    /**
     * Membership of the signed-in customer; empty when there is none.
     *
     * @throws DownstreamUnavailableException when user-service does not answer
     */
    Optional<Membership> findOwnMembership();
}
