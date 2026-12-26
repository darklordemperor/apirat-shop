package com.apirat.shop.user;

import com.apirat.shop.support.AdminActionLogConfiguration;
import com.apirat.shop.support.ServiceSupportConfiguration;
import com.apirat.shop.support.web.PersonalDataController;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({ServiceSupportConfiguration.class, AdminActionLogConfiguration.class, PersonalDataController.class})
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }
}
