package com.apirat.shop.inventory;

import com.apirat.shop.support.ServiceSupportConfiguration;
import com.apirat.shop.support.ShopStaffConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({ServiceSupportConfiguration.class, ShopStaffConfiguration.class})
public class InventoryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
