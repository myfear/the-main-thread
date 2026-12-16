package com.themainthread.spring;

import com.themainthread.quote.Pricing;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class QuoteApplication {
    public static void main(String[] args) {
        SpringApplication.run(QuoteApplication.class, args);
    }

    @Bean
    Pricing pricing(@Value("${pricing.strategy:scan}") String strategy) {
        return new Pricing(strategy);
    }
}
