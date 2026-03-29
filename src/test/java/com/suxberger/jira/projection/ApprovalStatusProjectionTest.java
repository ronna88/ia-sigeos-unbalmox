package com.suxberger.jira.projection;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApprovalStatusProjectionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void deserializacao_comValuesPendente() throws Exception {
        String json = """
                {
                  "values": [
                    {
                      "id": "approval-1",
                      "finalDecision": "pending",
                      "canAnswerApproval": true
                    }
                  ]
                }
                """;

        ApprovalStatusProjection status = objectMapper.readValue(json, ApprovalStatusProjection.class);

        assertEquals(1, status.values().size());
        assertEquals("approval-1", status.values().get(0).id());
        assertEquals("pending", status.values().get(0).finalDecision());
        assertTrue(status.values().get(0).canAnswerApproval());
    }

    @Test
    void deserializacao_comValuesAprovado() throws Exception {
        String json = """
                {
                  "values": [
                    {
                      "id": "approval-2",
                      "finalDecision": "approved",
                      "canAnswerApproval": false
                    }
                  ]
                }
                """;

        ApprovalStatusProjection status = objectMapper.readValue(json, ApprovalStatusProjection.class);

        assertEquals("approved", status.values().get(0).finalDecision());
        assertFalse(status.values().get(0).canAnswerApproval());
    }

    @Test
    void deserializacao_comArrayVazio() throws Exception {
        String json = """
                { "values": [] }
                """;

        ApprovalStatusProjection status = objectMapper.readValue(json, ApprovalStatusProjection.class);

        assertNotNull(status.values());
        assertTrue(status.values().isEmpty());
    }

    @Test
    void fromJson_valido() {
        String json = """
                {
                  "values": [
                    {
                      "id": "abc-123",
                      "finalDecision": "pending",
                      "canAnswerApproval": true
                    }
                  ]
                }
                """;

        ApprovalStatusProjection status = ApprovalStatusProjection.fromJson(json);

        assertNotNull(status);
        assertEquals("abc-123", status.values().get(0).id());
    }

    @Test
    void fromJson_jsonInvalido_retornaNull() {
        String json = "{ json invalido }";

        ApprovalStatusProjection status = ApprovalStatusProjection.fromJson(json);

        assertNull(status);
    }

    @Test
    void fromJson_camposDesconhecidosIgnorados() {
        String json = """
                {
                  "size": 10,
                  "isLastPage": true,
                  "values": [
                    {
                      "id": "x",
                      "finalDecision": "pending",
                      "canAnswerApproval": false,
                      "approvers": []
                    }
                  ]
                }
                """;

        ApprovalStatusProjection status = ApprovalStatusProjection.fromJson(json);

        assertNotNull(status);
        assertEquals("x", status.values().get(0).id());
    }
}
