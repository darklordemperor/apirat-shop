package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.SendBooksUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BooksJob {

    private static final Logger log = LoggerFactory.getLogger(BooksJob.class);

    private final SendBooksUseCase books;

    public BooksJob(SendBooksUseCase books) {
        this.books = books;
    }

    @Scheduled(cron = "${app.books.cron}", zone = "Asia/Bangkok")
    public void sendDaily() {
        int sent = books.sendDaily();
        if (sent > 0) {
            log.info("Sent {} checkouts to compare", sent);
        }
    }
}
