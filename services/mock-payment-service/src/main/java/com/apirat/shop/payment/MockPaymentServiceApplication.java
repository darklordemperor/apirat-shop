package com.apirat.shop.payment;

import com.apirat.shop.support.BookDifferencesConfiguration;
import com.apirat.shop.support.ServiceSupportConfiguration;
import com.apirat.shop.support.web.PersonalDataController;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({ServiceSupportConfiguration.class, BookDifferencesConfiguration.class, PersonalDataController.class})
public class MockPaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MockPaymentServiceApplication.class, args);
    }
}
