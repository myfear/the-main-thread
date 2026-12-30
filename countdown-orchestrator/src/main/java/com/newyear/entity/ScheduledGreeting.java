package com.newyear.entity;

import java.time.Instant;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "scheduled_greetings")
public class ScheduledGreeting extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "sender_name", nullable = false)
    public String senderName;

    @Column(name = "recipient_name", nullable = false)
    public String recipientName;

    @Column(name = "recipient_timezone", nullable = false)
    public String recipientTimezone;

    @Column(length = 1000)
    public String message;

    @Column(name = "target_delivery_time", nullable = false)
    public Instant targetDeliveryTime;

    @Column(name = "quartz_job_id", unique = true)
    public String quartzJobId;

    @Column(nullable = false)
    public boolean delivered;

    @Column(name = "delivered_at")
    public Instant deliveredAt;

    @Column(name = "delivery_channel")
    public String deliveryChannel;

    @Column(name = "contact_info")
    public String contactInfo;
}
