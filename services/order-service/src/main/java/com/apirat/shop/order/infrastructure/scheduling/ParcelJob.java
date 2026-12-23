package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.MoveParcelsUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ParcelJob {

    private final MoveParcelsUseCase parcels;

    public ParcelJob(MoveParcelsUseCase parcels) {
        this.parcels = parcels;
    }

    @Scheduled(fixedDelayString = "${app.order.parcel-poll-interval-ms:5000}")
    public void moveParcels() {
        parcels.moveDue();
    }
}
