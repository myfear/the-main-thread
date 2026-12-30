package com.newyear.dto;

public class GreetingRequest {
    public String senderName;
    public String recipientName;
    public String recipientTimezone;
    public String message;
    public String deliveryChannel;
    public String contactInfo;
    public boolean testMode;
    public int testDelaySeconds = 5;
}
