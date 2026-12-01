package com.monei;

import com.monei.common.config.RequiredEnvValidator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class MoneiApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(MoneiApplication.class);
        app.addListeners(new RequiredEnvValidator());
        app.run(args);
    }
}
