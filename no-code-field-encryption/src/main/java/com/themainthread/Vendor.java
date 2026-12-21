package com.themainthread;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;

@Entity
public class Vendor extends PanacheEntityBase {
    @Id
    public UUID id;
    public Instant created;
    public String company;
    public String country;
    @Column(name = "iban_ciphertext", nullable = false)
    public String encryptedIban;
    @Column(name = "tax_id_ciphertext", nullable = false)
    public String encryptedTaxId;
    @Column(name = "iban_suffix", length = 4, nullable = false)
    public String suffix;
}
