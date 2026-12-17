package com.example.entity;

import com.example.json.Views;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonView;

import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

@Entity
public class VideoPost extends Content {

    @JsonView(Views.Public.class)
    public String videoUrl;

    @JsonView(Views.Public.class)
    public int durationSeconds;

    @JsonView(Views.PremiumFeature.class)
    public String bitrate;

    @JsonView(Views.AdminFeature.class)
    public String fsk;

    @JsonView(Views.PremiumFeature.class)
    @JsonProperty("fileSize")
    @Transient
    public String getEstimatedFileSize() {
        int megabytesPerSecond = "4k".equals(bitrate) ? 50 : 5;
        return durationSeconds * megabytesPerSecond + " MB";
    }
}
