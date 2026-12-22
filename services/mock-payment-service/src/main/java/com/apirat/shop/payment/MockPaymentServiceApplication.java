package com.apirat.shop.payment;

import com.apirat.shop.support.ServiceSupportConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import(ServiceSupportConfiguration.class)
public class MockPaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MockPaymentServiceApplication.class, args);
    }
}
