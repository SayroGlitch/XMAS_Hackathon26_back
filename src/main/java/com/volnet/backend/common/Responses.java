package com.volnet.backend.common;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

import java.util.List;

/** Restrict JDBC projections to the endpoint's declared response fields. */
@Component
@RequiredArgsConstructor
public class Responses {
    private final ObjectMapper mapper;

    public <T> Api<T> one(Object result, Class<T> type) {
        return Api.ok(mapper.convertValue(result, type));
    }

    public <T> Api<List<T>> many(Object result, Class<T> type) {
        return Api.ok(
                mapper.convertValue(
                        result, mapper.getTypeFactory().constructCollectionType(List.class, type)));
    }
}
