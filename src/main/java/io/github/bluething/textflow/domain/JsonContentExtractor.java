package io.github.bluething.textflow.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

class JsonContentExtractor implements ContentExtractor {
    private static final Logger logger = LoggerFactory.getLogger(JsonContentExtractor.class.getName());
    private static final Set<String> SUPPORTED_MIME_TYPES = Set.of(
            "application/json",
            "text/json");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean canHandle(Path filePath, String detectedMimeType) {
        return switch (detectedMimeType){
            case String mime when SUPPORTED_MIME_TYPES.contains(mime) -> true;
            case null -> filePath.getFileName().toString().toLowerCase().endsWith(".json");
            default -> false;
        };
    }

    @Override
    public TextContent extract(Path filePath, String detectedMimeType) throws IOException {
        try {
            String jsonContent = Files.readString(filePath);
            var rootNode = objectMapper.readTree(jsonContent);

            StringBuilder textContent = new StringBuilder();
            extractTextFromJsonNode(rootNode, textContent, true);

            String extractedText = textContent.toString().trim();

            long fileSize = Files.size(filePath);
            String title = extractTitle(rootNode);

            ContentMetadata metadata = ContentMetadata.of(title, "UT-8", fileSize)
                    .withProperty("json-root-type", rootNode.getNodeType().toString())
                    .withProperty("json-fields-count", String.valueOf(countFields(rootNode)));

            logger.debug("Extracted {} characters from JSON file: {} (fields: {})",
                    extractedText.length(), filePath.getFileName(), countFields(rootNode));

            return TextContent.of(extractedText, filePath.getFileName().toString(),
                    getFileType(), detectedMimeType != null ? detectedMimeType : "application/json", metadata);
        } catch (Exception ex) {
            throw new IOException("Failed to parse JSON file: " + filePath, ex);
        }
    }
    private void extractTextFromJsonNode(JsonNode node, StringBuilder textContent, boolean isIncludeFileNames) {
        switch (node) {
            case JsonNode n when n.isTextual() -> {
                String textValue = n.asText().trim();
                if (!textValue.isEmpty()) {
                    appendWithSpace(textContent, textValue);
                }
            }
            case JsonNode n when n.isArray() -> {
                for (var arrayElement : n) {
                    extractTextFromJsonNode(arrayElement, textContent, isIncludeFileNames);
                }
            }
            case JsonNode n when n.isObject() -> {
                n.properties().forEach(entry -> {
                    if (isIncludeFileNames && !entry.getKey().trim().isEmpty()) {
                        appendWithSpace(textContent, entry.getKey());
                    }
                    extractTextFromJsonNode(entry.getValue(), textContent, isIncludeFileNames);
                });
            }
            default -> {
                // Handle other types (numbers, booleans) if needed
            }
        }
    }
    private void appendWithSpace(StringBuilder sb, String text) {
        if (!sb.isEmpty()) {
            sb.append(" ");
        }
        sb.append(text);
    }
    private String extractTitle(JsonNode rootNode) {
        String[] titleFields = {"title", "name", "label", "description"};

        for (String field : titleFields) {
            var titleNode = rootNode.get(field);
            if (titleNode != null && titleNode.isTextual()) {
                return titleNode.asText();
            }
        }

        return null;
    }
    private int countFields(JsonNode node) {
        return switch (node) {
            case JsonNode n when n.isObject() -> n.size();
            case JsonNode n when n.isArray() -> n.size();
            default -> 0;
        };
    }

    @Override
    public String getFileType() {
        return "JSON";
    }

    @Override
    public Set<String> getSupportedMimeTypes() {
        return SUPPORTED_MIME_TYPES;
    }
}
