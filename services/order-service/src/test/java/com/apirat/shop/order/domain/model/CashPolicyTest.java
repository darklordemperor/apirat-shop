package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.order.domain.model.CashPolicy.Refusal;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class CashPolicyTest {

    private final CashPolicy policy = new CashPolicy(new BigDecimal("5000"), 2, Duration.ofDays(90));

    @Test
    void refusesExpensiveGoodsAndCustomersWhoDoNotAcceptParcels() {
        assertThat(policy.refusal(new BigDecimal("5000.00"), 1)).isNull();
        assertThat(policy.refusal(new BigDecimal("5000.01"), 1)).isEqualTo(Refusal.TOO_EXPENSIVE);
        assertThat(policy.refusal(BigDecimal.ONE, 2)).isEqualTo(Refusal.PARCELS_NOT_ACCEPTED);
        assertThat(policy.refusal(new BigDecimal("5000.01"), 3)).isEqualTo(Refusal.PARCELS_NOT_ACCEPTED);
    }
}
