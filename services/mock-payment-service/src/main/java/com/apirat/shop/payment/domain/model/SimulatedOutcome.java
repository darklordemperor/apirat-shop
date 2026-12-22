package com.apirat.shop.payment.domain.model;

public enum SimulatedOutcome {
    SUCCESS(PaymentStatus.SUCCEEDED),
    FAILURE(PaymentStatus.FAILED),
    TIMEOUT(PaymentStatus.PROCESSING);

    private final PaymentStatus resultingStatus;

    SimulatedOutcome(PaymentStatus resultingStatus) {
        this.resultingStatus = resultingStatus;
    }

    public PaymentStatus resultingStatus() {
        return resultingStatus;
    }
}
