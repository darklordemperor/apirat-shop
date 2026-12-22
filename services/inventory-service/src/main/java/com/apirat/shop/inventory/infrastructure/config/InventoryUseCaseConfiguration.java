package com.apirat.shop.inventory.infrastructure.config;

import com.apirat.shop.inventory.application.port.EventOutbox;
import com.apirat.shop.inventory.application.port.ProcessedEvents;
import com.apirat.shop.inventory.application.port.ReservationRepository;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.application.port.TransactionRunner;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.application.usecase.ReserveStockUseCase;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class InventoryUseCaseConfiguration {

    @Bean
    public ManageStockUseCase manageStockUseCase(
            StockRepository stock,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageStockUseCase(stock, processedEvents, transactions, clock);
    }

    @Bean
    public ReserveStockUseCase reserveStockUseCase(
            StockRepository stock,
            ReservationRepository reservations,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReserveStockUseCase(stock, reservations, processedEvents, outbox, transactions, clock);
    }
}
