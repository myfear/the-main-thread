package com.example;

import org.jboss.logging.Logger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class AuthorService {

    private static final Logger LOG = Logger.getLogger(AuthorService.class);

    @Transactional
    public void printAllBritish() {
        Author_.repo().findByCountry("UK").forEach(author -> LOG.info(author.name));
    }

    @Transactional
    public long promoteBritishAuthors() {
        var authors = Author_.repo().findByCountry("UK");
        authors.forEach(author -> author.name += " (Featured)");
        return authors.size();
    }

    @Transactional
    public void transferAuthors(String fromCountry, String toCountry) {
        Author_.repo().findByCountry(fromCountry)
                .forEach(author -> author.country = toCountry);
    }
}
