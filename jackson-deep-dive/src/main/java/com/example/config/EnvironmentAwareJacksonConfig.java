package com.example.config;

import jakarta.inject.Singleton;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import io.quarkus.runtime.configuration.ConfigUtils;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Singleton
public class EnvironmentAwareJacksonConfig implements JsonMapperBuilderCustomizer {

    @Override
    public void customize(JsonMapper.Builder builder) {
        builder.configure(SerializationFeature.INDENT_OUTPUT, ConfigUtils.isProfileActive("dev"));
    }
}
