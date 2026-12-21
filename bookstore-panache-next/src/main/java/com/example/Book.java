package com.example;

import java.util.List;

import io.quarkus.data.hibernate.RecordEntity;
import io.quarkus.data.hibernate.RecordRepository;
import io.smallrye.mutiny.Uni;
import jakarta.data.repository.Find;
import jakarta.data.repository.Query;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "books")
public class Book extends RecordEntity.Reactive {

    @Column(nullable = false)
    public String title;

    public int year;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "author_id")
    public Author author;

    public interface Repo extends RecordRepository.Reactive<Book> {

        @Find
        Uni<List<Book>> findByTitle(String title);

        @Query("where year >= :year order by year desc")
        Uni<List<Book>> findPublishedSince(int year);

        @Query("delete from Book where year < :year")
        Uni<Integer> deleteOlderThan(int year);
    }
}
