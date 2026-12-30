package com.newyear.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import org.jboss.logging.Logger;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;

import com.newyear.dto.GreetingRequest;
import com.newyear.entity.ScheduledGreeting;
import com.newyear.job.GreetingDeliveryJob;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class GreetingSchedulerService {
    private static final Logger LOG = Logger.getLogger(GreetingSchedulerService.class);

    private final Scheduler scheduler;

    public GreetingSchedulerService(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    static Instant nextNewYear(Instant now, ZoneId zone) {
        int nextYear = now.atZone(zone).getYear() + 1;
        return LocalDate.of(nextYear, 1, 1).atStartOfDay(zone).toInstant();
    }

    @Transactional
    public ScheduledGreeting scheduleGreeting(GreetingRequest request, ZoneId zone) {
        Instant now = Instant.now();
        ScheduledGreeting greeting = new ScheduledGreeting();
        greeting.senderName = request.senderName;
        greeting.recipientName = request.recipientName;
        greeting.recipientTimezone = zone.getId();
        greeting.message = request.message;
        greeting.deliveryChannel = request.deliveryChannel;
        greeting.contactInfo = request.contactInfo;
        greeting.targetDeliveryTime = request.testMode
                ? now.plusSeconds(request.testDelaySeconds)
                : nextNewYear(now, zone);
        greeting.persist();

        greeting.quartzJobId = "greeting-" + greeting.id;
        JobDetail job = JobBuilder.newJob(GreetingDeliveryJob.class)
                .withIdentity(greeting.quartzJobId, "greetings")
                .usingJobData("greetingId", greeting.id.toString())
                .build();
        Trigger trigger = TriggerBuilder.newTrigger()
                .withIdentity("trigger-" + greeting.quartzJobId, "greetings")
                .startAt(Date.from(greeting.targetDeliveryTime))
                .build();
        try {
            scheduler.scheduleJob(job, trigger);
        } catch (SchedulerException e) {
            throw new IllegalStateException("Scheduling failed", e);
        }
        LOG.infof("Scheduled greeting %d for %s", greeting.id, greeting.targetDeliveryTime);
        return greeting;
    }
}
