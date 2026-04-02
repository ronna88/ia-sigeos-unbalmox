package com.suxberger.ai.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.exception.MappingException;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class Utils {

    private final ObjectMapper objectMapper;

    public Utils(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public <T> T mapperProjection(String content, Class<T> clazz) {
        try {
            return objectMapper.readValue(content, clazz);
        } catch (Exception e) {
            throw new MappingException("Falha ao mapear JSON para " + clazz.getSimpleName(), e);
        }
    }

}
