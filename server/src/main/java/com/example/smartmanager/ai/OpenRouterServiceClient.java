package com.example.smartmanager.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class OpenRouterServiceClient {

    public static final String EXCLUSIVE_MODEL = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free";

    @Value("${app.ai.openrouter.api-key:${OPENROUTER_API_KEY:}}")
    private String openrouterApiKey;

    @Value("${app.ai.openrouter.model:nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free}")
    private String configuredModel = EXCLUSIVE_MODEL;

    @Value("${app.public-url:http://localhost:3000}")
    private String appPublicUrl = "http://localhost:3000";

    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate = createRestTemplate();

    private static final String OPENROUTER_API_URL = "https://openrouter.ai/api/v1/chat/completions";

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(60000);
        return new RestTemplate(factory);
    }

    public String generateContent(String prompt) {
        if (openrouterApiKey == null || openrouterApiKey.trim().isEmpty()) {
            throw new IllegalStateException("AI không thể sử dụng do chưa được cấu hình OPENROUTER_API_KEY.");
        }
        return callOpenRouter(openrouterApiKey.trim(), prompt);
    }

    private String resolveModel() {
        return (configuredModel != null && !configuredModel.isBlank()) ? configuredModel.trim() : EXCLUSIVE_MODEL;
    }

    private String callOpenRouter(String key, String prompt) {
        String model = resolveModel();
        try {
            Map<String, Object> message = new HashMap<>();
            message.put("role", "user");
            message.put("content", prompt);

            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model);
            requestBody.put("messages", Collections.singletonList(message));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + key);
            headers.set("HTTP-Referer", appPublicUrl != null ? appPublicUrl : "http://localhost:3000");
            headers.set("X-Title", "Homix Smart Task Manager");

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
            ResponseEntity<String> response = restTemplate.postForEntity(OPENROUTER_API_URL, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode root = objectMapper.readTree(response.getBody());
                if (root.has("error")) {
                    String errMsg = root.path("error").path("message").asText(root.path("error").toString());
                    throw new RuntimeException("OpenRouter báo lỗi: " + errMsg);
                }

                JsonNode textNode = root.path("choices").path(0).path("message").path("content");
                if (textNode.isTextual() && !textNode.asText().isBlank()) {
                    String content = textNode.asText().trim();
                    content = content.replaceAll("(?s)<think>.*?</think>", "").trim();
                    // Handle unclosed <think> tag if model truncated mid-thought
                    int openThink = content.indexOf("<think>");
                    if (openThink >= 0) {
                        content = content.substring(0, openThink).trim();
                    }
                    if (!content.isBlank()) {
                        log.info("Gọi thành công OpenRouter API với model {}!", model);
                        return content;
                    }
                }
            }
            throw new RuntimeException("Model " + model + " trả về phản hồi rỗng.");
        } catch (RuntimeException e) {
            if (e.getMessage() != null && e.getMessage().startsWith("Không thể kết nối tới AI")) {
                throw e;
            }
            log.error("Gọi OpenRouter API với model {} thất bại: {}", model, e.getMessage());
            throw new RuntimeException("Không thể kết nối tới AI (" + model + "): " + e.getMessage(), e);
        } catch (Exception e) {
            log.error("Gọi OpenRouter API với model {} thất bại: {}", model, e.getMessage());
            throw new RuntimeException("Không thể kết nối tới AI (" + model + "): " + e.getMessage(), e);
        }
    }

    /**
     * Parse danh sách các subtask từ phản hồi JSON của AI.
     */
    public List<String> parseSubtasks(String rawAiResponse) {
        if (rawAiResponse == null || rawAiResponse.trim().isEmpty()) {
            return Collections.emptyList();
        }

        String cleaned = rawAiResponse.trim();
        if (cleaned.startsWith("```")) {
            int firstLineBreak = cleaned.indexOf("\n");
            int lastBackticks = cleaned.lastIndexOf("```");
            if (firstLineBreak != -1 && lastBackticks > firstLineBreak) {
                cleaned = cleaned.substring(firstLineBreak + 1, lastBackticks).trim();
            }
        }

        int arrayStart = cleaned.indexOf('[');
        int arrayEnd = cleaned.lastIndexOf(']');
        if (arrayStart != -1 && arrayEnd > arrayStart) {
            cleaned = cleaned.substring(arrayStart, arrayEnd + 1);
        }

        try {
            JsonNode node = objectMapper.readTree(cleaned);
            List<String> subtasks = new ArrayList<>();
            if (node.isArray()) {
                for (JsonNode item : node) {
                    if (item.isTextual()) {
                        subtasks.add(item.asText());
                    } else if (item.isObject() && item.has("title")) {
                        subtasks.add(item.get("title").asText());
                    }
                }
            }
            return subtasks;
        } catch (Exception e) {
            log.error("Không thể phân tích định dạng JSON subtask từ AI: {}", rawAiResponse, e);
            throw new RuntimeException("Phản hồi từ AI không đúng định dạng JSON mảng công việc con.", e);
        }
    }
}

