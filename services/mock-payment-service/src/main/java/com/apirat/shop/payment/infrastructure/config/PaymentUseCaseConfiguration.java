package com.apirat.shop.payment.infrastructure.config;

import com.apirat.shop.payment.application.port.PaymentBooks;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.application.port.RefundRepository;
import com.apirat.shop.payment.application.port.WalletRepository;
import com.apirat.shop.payment.application.usecase.CollectCashUseCase;
import com.apirat.shop.payment.application.usecase.CompareBooksUseCase;
import com.apirat.shop.payment.application.usecase.ManageWalletUseCase;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import com.apirat.shop.payment.application.usecase.WalletLedger;
import com.apirat.shop.support.port.BookDifferences;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PaymentUseCaseConfiguration {

    @Bean
    public WalletLedger walletLedger(WalletRepository wallets) {
        return new WalletLedger(wallets);
    }

    @Bean
    public ManageWalletUseCase manageWalletUseCase(
            WalletRepository wallets,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        return new ManageWalletUseCase(wallets, ledger, processedEvents, transactions, clock);
    }

    @Bean
    public ProcessPaymentUseCase processPaymentUseCase(
            PaymentRepository payments,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new ProcessPaymentUseCase(payments, ledger, processedEvents, outbox, transactions, clock);
    }

    @Bean
    public CollectCashUseCase collectCashUseCase(
            PaymentRepository payments, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        return new CollectCashUseCase(payments, processedEvents, transactions, clock);
    }

    @Bean
    public RefundOrderUseCase refundOrderUseCase(
            PaymentRepository payments,
            RefundRepository refunds,
            CollectCashUseCase cash,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        return new RefundOrderUseCase(payments, refunds, cash, ledger, processedEvents, outbox, transactions, clock);
    }

    @Bean
    public CompareBooksUseCase compareBooksUseCase(
            PaymentBooks books,
            BookDifferences differences,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        return new CompareBooksUseCase(books, differences, processedEvents, transactions, clock);
    }
}
