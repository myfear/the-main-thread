package com.newyear.service;

import java.time.Instant;

import com.newyear.entity.ScheduledGreeting;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class GreetingDeliveryService {
    private final Event<ScheduledGreeting> delivered;

    public GreetingDeliveryService(Event<ScheduledGreeting> delivered) {
        this.delivered = delivered;
    }

    @Transactional
    public void deliver(Long id) {
        ScheduledGreeting greeting = ScheduledGreeting.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (greeting == null || greeting.delivered) {
            return;
        }
        greeting.delivered = true;
        greeting.deliveredAt = Instant.now();
        delivered.fire(greeting);
    }
}
