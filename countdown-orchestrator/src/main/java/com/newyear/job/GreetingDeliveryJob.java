package com.newyear.job;

import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import com.newyear.service.GreetingDeliveryService;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class GreetingDeliveryJob implements Job {
    private final GreetingDeliveryService delivery;

    public GreetingDeliveryJob(GreetingDeliveryService delivery) {
        this.delivery = delivery;
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException {
        String id = context.getJobDetail().getJobDataMap().getString("greetingId");
        try {
            delivery.deliver(Long.valueOf(id));
        } catch (RuntimeException e) {
            throw new JobExecutionException(e);
        }
    }
}
