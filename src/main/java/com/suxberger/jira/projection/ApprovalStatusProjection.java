package com.suxberger.jira.projection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ApprovalStatusProjection(
        List<ValuesProjection> values
) {
    public static ApprovalStatusProjection fromJson(String responseBody) {
        try {
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return objectMapper.readValue(responseBody, ApprovalStatusProjection.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            e.printStackTrace();
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ValuesProjection(
            String id,
            String finalDecision,
            Boolean canAnswerApproval
    ) {
    }
}
