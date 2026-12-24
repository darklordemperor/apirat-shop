package com.apirat.shop.inventory.infrastructure.config;

import com.apirat.shop.inventory.application.port.ReservationRepository;
import com.apirat.shop.inventory.application.port.StockBooks;
import com.apirat.shop.inventory.application.port.StockHistory;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.application.usecase.CompareBooksUseCase;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.application.usecase.ProductStockAnnouncer;
import com.apirat.shop.inventory.application.usecase.ReserveStockUseCase;
import com.apirat.shop.inventory.application.usecase.StockMover;
import com.apirat.shop.support.port.BookDifferences;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class InventoryUseCaseConfiguration {

    @Bean
    public ProductStockAnnouncer productStockAnnouncer(StockRepository stock, EventOutbox outbox, Clock clock) {
        return new ProductStockAnnouncer(stock, outbox, clock);
    }

    @Bean
    public StockMover stockMover(StockRepository stock, StockHistory history, ProductStockAnnouncer announcer) {
        return new StockMover(stock, history, announcer);
    }

    @Bean
    public ManageStockUseCase manageStockUseCase(
            StockRepository stock,
            StockHistory history,
            StockMover mover,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ManageStockUseCase(stock, history, mover, processedEvents, transactions, clock);
    }

    @Bean
    public ReserveStockUseCase reserveStockUseCase(
            StockRepository stock,
            StockMover mover,
            ProductStockAnnouncer announcer,
            ReservationRepository reservations,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ReserveStockUseCase(
                stock, mover, announcer, reservations, processedEvents, outbox, transactions, clock);
    }

    @Bean
    public CompareBooksUseCase compareBooksUseCase(
            StockBooks books,
            BookDifferences differences,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new CompareBooksUseCase(books, differences, processedEvents, transactions, clock);
    }
}
