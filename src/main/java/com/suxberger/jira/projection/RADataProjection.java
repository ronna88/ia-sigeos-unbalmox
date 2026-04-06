package com.suxberger.jira.projection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RADataProjection(
        String key,
        FieldsProjection fields
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FieldsProjection(
            DescriptionProjection description,
            String summary,
            CreatorProjection creator,
            String customfield_10085, // Número da OS
            String customfield_10283, // Número SIPAC
            OSDescription customfield_10286,
            SIPACDescription customfield_10285,
            JustificativaDescription customfield_10287
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OSDescription(@JsonProperty("content")
                                    List<DescriptionProjection.ContentBlock> content) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ContentBlock(
                String type,
                @JsonProperty("content")
                List<DescriptionProjection.InlineContent> content
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineContent(
                String type,
                String text,
                @JsonProperty("attrs")
                DescriptionProjection.InlineAttrs attrs
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineAttrs(
                String url
        ) {
        }

        public String extractPlainText() {
            if (content == null || content.isEmpty()) {
                return "";
            }

            StringBuilder plainText = new StringBuilder();
            for (DescriptionProjection.ContentBlock block : content) {
                if (block.content != null) {
                    for (DescriptionProjection.InlineContent inlineContent : block.content) {
                        if ("text".equals(inlineContent.type) && inlineContent.text != null && !inlineContent.text.isBlank()) {
                            plainText.append(inlineContent.text);
                        }
                    }
                }
                plainText.append("\n");
            }
            return plainText.toString().trim();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SIPACDescription(@JsonProperty("content")
                                       List<DescriptionProjection.ContentBlock> content) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ContentBlock(
                String type,
                @JsonProperty("content")
                List<DescriptionProjection.InlineContent> content
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineContent(
                String type,
                String text,
                @JsonProperty("attrs")
                DescriptionProjection.InlineAttrs attrs
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineAttrs(
                String url
        ) {
        }

        public String extractPlainText() {
            if (content == null || content.isEmpty()) {
                return "";
            }

            StringBuilder plainText = new StringBuilder();
            for (DescriptionProjection.ContentBlock block : content) {
                if (block.content != null) {
                    for (DescriptionProjection.InlineContent inlineContent : block.content) {
                        if ("text".equals(inlineContent.type) && inlineContent.text != null && !inlineContent.text.isBlank()) {
                            plainText.append(inlineContent.text);
                        }
                    }
                }
                plainText.append("\n");
            }
            return plainText.toString().trim();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JustificativaDescription(@JsonProperty("content")
                                               List<DescriptionProjection.ContentBlock> content) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ContentBlock(
                String type,
                @JsonProperty("content")
                List<DescriptionProjection.InlineContent> content
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineContent(
                String type,
                String text,
                @JsonProperty("attrs")
                DescriptionProjection.InlineAttrs attrs
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineAttrs(
                String url
        ) {
        }

        public String extractPlainText() {
            if (content == null || content.isEmpty()) {
                return "";
            }

            StringBuilder plainText = new StringBuilder();
            for (DescriptionProjection.ContentBlock block : content) {
                if (block.content != null) {
                    for (DescriptionProjection.InlineContent inlineContent : block.content) {
                        if ("text".equals(inlineContent.type) && inlineContent.text != null && !inlineContent.text.isBlank()) {
                            plainText.append(inlineContent.text);
                        }
                    }
                }
                plainText.append("\n");
            }
            return plainText.toString().trim();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreatorProjection(String displayName){}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DescriptionProjection(@JsonProperty("content")
                                            List<ContentBlock> content) {

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record ContentBlock(
                String type,
                @JsonProperty("content")
                List<InlineContent> content
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineContent(
                String type,
                String text,
                @JsonProperty("attrs")
                InlineAttrs attrs
        ) {
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record InlineAttrs(
                String url
        ) {
        }


        public String extractSipac() {
            String texto = extractPlainText();
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("(?i)(?:n[úu]mero\\s+)?sipac:\\s*(\\S+)")
                    .matcher(texto);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return "";
        }

        public String extractPlainText() {
            if (content == null || content.isEmpty()) {
                return "";
            }

            StringBuilder plainText = new StringBuilder();
            for (ContentBlock block : content) {
                if (block.content != null) {
                    for (InlineContent inlineContent : block.content) {
                        if ("text".equals(inlineContent.type) && inlineContent.text != null && !inlineContent.text.isBlank()) {
                            plainText.append(inlineContent.text);
                        }
                    }
                }
                plainText.append("\n");
            }
            return plainText.toString().trim();
        }

        public String extractOsChave() {
            String texto = extractPlainText();

            // Busca pelo padrão "Número da OS: UNB-XXXXX"
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("(UNB-\\d+)")
                    .matcher(texto);
            if (matcher.find()) {
                return matcher.group(1);
            }

            // Fallback: busca em links inline
            if (content != null) {
                for (ContentBlock block : content) {
                    if (block.content != null) {
                        for (InlineContent inlineContent : block.content) {
                            if ("inlineCard".equals(inlineContent.type) && inlineContent.attrs != null && inlineContent.attrs.url != null) {
                                String url = inlineContent.attrs.url;
                                return url.substring(url.lastIndexOf("/") + 1);
                            }
                        }
                    }
                }
            }
            return "";
        }

    }
}
