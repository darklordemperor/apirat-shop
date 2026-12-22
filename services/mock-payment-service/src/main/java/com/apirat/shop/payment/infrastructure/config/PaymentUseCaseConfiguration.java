package com.apirat.shop.payment.infrastructure.config;

import com.apirat.shop.payment.application.port.EventOutbox;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.application.port.ProcessedEvents;
import com.apirat.shop.payment.application.port.RefundRepository;
import com.apirat.shop.payment.application.port.TransactionRunner;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PaymentUseCaseConfiguration {

    @Bean
    public ProcessPaymentUseCase processPaymentUseCase(
            PaymentRepository payments,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new ProcessPaymentUseCase(payments, processedEvents, outbox, transactions, clock);
    }

    @Bean
    public RefundOrderUseCase refundOrderUseCase(
            PaymentRepository payments,
            RefundRepository refunds,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        return new RefundOrderUseCase(payments, refunds, processedEvents, outbox, transactions, clock);
    }
}
