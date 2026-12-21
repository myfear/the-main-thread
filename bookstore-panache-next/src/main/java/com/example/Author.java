package com.example;

import java.util.List;
import java.util.Optional;

import io.quarkus.data.hibernate.ManagedEntity;
import io.quarkus.data.hibernate.ManagedRepository;
import io.quarkus.data.hibernate.RecordRepository;
import io.smallrye.mutiny.Uni;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "authors")
public class Author extends ManagedEntity {

    @Column(nullable = false)
    public String name;

    public String country;

    public interface Repo extends ManagedRepository<Author> {

        @Find
        Optional<Author> findByName(String name);

        @Query("where country = :country order by name")
        List<Author> findByCountry(String country);

        @Query("delete from Author where country = :country")
        long deleteByCountry(String country);
    }

    public interface ReadRepo extends RecordRepository.Reactive<Author> {
        @Query("where country = :country order by name")
        Uni<List<Author>> catalog(String country);
    }
}
