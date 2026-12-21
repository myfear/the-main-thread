package com.example.service;

import java.util.Map;

import com.example.model.ProductJ;

import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@ApplicationScoped
public class JacksonService {
    private final ObjectMapper mapper;

    public JacksonService(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String toJson(ProductJ product) {
        return mapper.writeValueAsString(product);
    }

    public ProductJ fromJson(String json) {
        return mapper.readValue(json, ProductJ.class);
    }

    public Map<String, Object> toMap(ProductJ product) {
        return mapper.convertValue(product, new TypeReference<Map<String, Object>>() {
        });
    }
}
