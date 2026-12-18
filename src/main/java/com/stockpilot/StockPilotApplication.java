package com.stockpilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * StockPilot entry point.
 * Run this class (or `mvn spring-boot:run`) and open http://localhost:8080
 */
@SpringBootApplication
public class StockPilotApplication {
    public static void main(String[] args) {
        SpringApplication.run(StockPilotApplication.class, args);
    }
}
