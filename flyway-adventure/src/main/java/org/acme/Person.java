package org.acme;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;

import org.hibernate.annotations.Generated;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;

@Entity
public class Person extends PanacheEntityBase {
    @Id
    @SequenceGenerator(name = "people", sequenceName = "person_seq", allocationSize = 50)
    @GeneratedValue(generator = "people")
    public Long id;

    public String name;
    public String email;

    @Generated
    @Column(name = "registered_at", updatable = false)
    public LocalDateTime registeredAt;
}
