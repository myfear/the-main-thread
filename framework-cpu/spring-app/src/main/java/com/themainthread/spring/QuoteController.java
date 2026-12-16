package com.themainthread.spring;

import com.themainthread.quote.Pricing;
import com.themainthread.quote.Quote;
import com.themainthread.quote.QuoteRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class QuoteController {
    private final Pricing pricing;

    QuoteController(Pricing pricing) {
        this.pricing = pricing;
    }

    @PostMapping("/quotes")
    ResponseEntity<Quote> quote(@RequestBody QuoteRequest request) {
        return ResponseEntity.of(pricing.quote(request));
    }

    @ExceptionHandler({ IllegalArgumentException.class, HttpMessageNotReadableException.class })
    ResponseEntity<Void> invalidRequest() {
        return ResponseEntity.badRequest().build();
    }
}
