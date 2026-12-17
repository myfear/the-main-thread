package com.example.entity;

import java.math.BigDecimal;

import com.example.json.Views;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonView;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Transient;

@Entity
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "content_type")
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = TextPost.class, name = "text"),
    @JsonSubTypes.Type(value = VideoPost.class, name = "video")
})
public abstract class Content extends PanacheEntityBase {

    @Id
    @JsonView(Views.Public.class)
    public Long id;

    @JsonView(Views.Public.class)
    public String title;

    @JsonView(Views.Public.class)
    public String author;

    @JsonView(Views.Authenticated.class)
    public int views;

    @JsonView(Views.PremiumFeature.class)
    @JsonProperty("adRevenue")
    @Transient
    public BigDecimal getAdRevenue() {
        return BigDecimal.valueOf(views * 5L, 2);
    }
}
