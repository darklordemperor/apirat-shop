package com.apirat.shop.order;

import com.apirat.shop.support.AdminActionLogConfiguration;
import com.apirat.shop.support.ServiceSupportConfiguration;
import com.apirat.shop.support.ShopStaffConfiguration;
import com.apirat.shop.support.messaging.PersonalDataEraser;
import com.apirat.shop.support.web.PersonalDataController;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({
    ServiceSupportConfiguration.class,
    AdminActionLogConfiguration.class,
    ShopStaffConfiguration.class,
    PersonalDataController.class,
    PersonalDataEraser.class
})
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
