package com.suxberger.jira.projection;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RADataProjectionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // --- extractPlainText ---

    @Test
    void extractPlainText_comTextoSimples() {
        var description = buildDescription(
                List.of(inlineText("Solicitação de material para manutenção predial."))
        );

        String result = description.extractPlainText();

        assertEquals("Solicitação de material para manutenção predial.", result);
    }

    @Test
    void extractPlainText_comMultiplosBlocos() {
        var description = buildDescription(
                List.of(inlineText("Linha 1")),
                List.of(inlineText("Linha 2"))
        );

        String result = description.extractPlainText();

        assertEquals("Linha 1\nLinha 2", result);
    }

    @Test
    void extractPlainText_comContentNull() {
        var description = new RADataProjection.DescriptionProjection(null);

        String result = description.extractPlainText();

        assertEquals("", result);
    }

    @Test
    void extractPlainText_comContentVazio() {
        var description = new RADataProjection.DescriptionProjection(List.of());

        String result = description.extractPlainText();

        assertEquals("", result);
    }

    @Test
    void extractPlainText_ignoraInlineNaoTexto() {
        var inlineCard = new RADataProjection.DescriptionProjection.InlineContent(
                "inlineCard", null, new RADataProjection.DescriptionProjection.InlineAttrs("https://jira.example.com/UNB-123")
        );
        var description = buildDescription(
                List.of(inlineText("Texto visível"), inlineCard)
        );

        String result = description.extractPlainText();

        assertEquals("Texto visível", result);
    }

    // --- extractSipac ---

    @Test
    void extractSipac_presente() {
        var description = buildDescription(
                List.of(inlineText("Número SIPAC: 123456789"))
        );

        assertEquals("123456789", description.extractSipac());
    }

    @Test
    void extractSipac_presenteSemAcento() {
        var description = buildDescription(
                List.of(inlineText("Numero sipac: 987654321"))
        );

        assertEquals("987654321", description.extractSipac());
    }

    @Test
    void extractSipac_ausente() {
        var description = buildDescription(
                List.of(inlineText("Nenhum número informado."))
        );

        assertEquals("NAO", description.extractSipac());
    }

    @Test
    void extractSipac_comTextoAoRedor() {
        var description = buildDescription(
                List.of(inlineText("Dados da solicitação\nNúmero SIPAC: 555\nOutras informações"))
        );

        assertEquals("555", description.extractSipac());
    }

    // --- extractOsChave ---

    @Test
    void extractOsChave_noTexto() {
        var description = buildDescription(
                List.of(inlineText("Número da OS: UNB-12345"))
        );

        assertEquals("UNB-12345", description.extractOsChave());
    }

    @Test
    void extractOsChave_emLinkInline() {
        var inlineCard = new RADataProjection.DescriptionProjection.InlineContent(
                "inlineCard", null,
                new RADataProjection.DescriptionProjection.InlineAttrs("https://jira.example.com/browse/UNB-999")
        );
        var description = buildDescription(List.of(inlineCard));

        assertEquals("UNB-999", description.extractOsChave());
    }

    @Test
    void extractOsChave_ausente() {
        var description = buildDescription(
                List.of(inlineText("Sem referência a OS."))
        );

        assertEquals("", description.extractOsChave());
    }

    @Test
    void extractOsChave_prefereTextoSobreLink() {
        var inlineCard = new RADataProjection.DescriptionProjection.InlineContent(
                "inlineCard", null,
                new RADataProjection.DescriptionProjection.InlineAttrs("https://jira.example.com/browse/UNB-111")
        );
        var description = buildDescription(
                List.of(inlineText("OS: UNB-222"), inlineCard)
        );

        // Texto é verificado primeiro
        assertEquals("UNB-222", description.extractOsChave());
    }

    // --- Deserialização JSON ---

    @Test
    void deserializacaoJson_completa() throws Exception {
        String json = """
                {
                  "key": "RA-100",
                  "fields": {
                    "summary": "Compra de papel A4",
                    "description": {
                      "content": [
                        {
                          "type": "paragraph",
                          "content": [
                            { "type": "text", "text": "Número SIPAC: 12345" }
                          ]
                        },
                        {
                          "type": "paragraph",
                          "content": [
                            { "type": "text", "text": "Número da OS: UNB-500" }
                          ]
                        }
                      ]
                    }
                  }
                }
                """;

        RADataProjection ra = objectMapper.readValue(json, RADataProjection.class);

        assertEquals("RA-100", ra.key());
        assertEquals("Compra de papel A4", ra.fields().summary());
        assertEquals("12345", ra.fields().description().extractSipac());
        assertEquals("UNB-500", ra.fields().description().extractOsChave());
        assertTrue(ra.fields().description().extractPlainText().contains("Número SIPAC: 12345"));
    }

    @Test
    void deserializacaoJson_camposDesconhecidosIgnorados() throws Exception {
        String json = """
                {
                  "key": "RA-200",
                  "expand": "operations",
                  "id": "99999",
                  "fields": {
                    "summary": "Teste",
                    "customfield_10000": "valor",
                    "description": { "content": [] }
                  }
                }
                """;

        RADataProjection ra = objectMapper.readValue(json, RADataProjection.class);

        assertEquals("RA-200", ra.key());
        assertEquals("Teste", ra.fields().summary());
    }

    // --- Helpers ---

    @SafeVarargs
    private RADataProjection.DescriptionProjection buildDescription(List<RADataProjection.DescriptionProjection.InlineContent>... blocks) {
        List<RADataProjection.DescriptionProjection.ContentBlock> contentBlocks = java.util.Arrays.stream(blocks)
                .map(inlines -> new RADataProjection.DescriptionProjection.ContentBlock("paragraph", inlines))
                .toList();
        return new RADataProjection.DescriptionProjection(contentBlocks);
    }

    private RADataProjection.DescriptionProjection.InlineContent inlineText(String text) {
        return new RADataProjection.DescriptionProjection.InlineContent("text", text, null);
    }
}
