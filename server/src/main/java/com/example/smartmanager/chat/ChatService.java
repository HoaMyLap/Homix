package com.example.smartmanager.chat;

import com.example.smartmanager.minio.MinioService;
import com.example.smartmanager.users.UserEntity;
import com.example.smartmanager.users.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private MinioService minioService;

    private String refreshAttachmentUrlInContent(String content) {
        if (minioService == null || content == null || !content.startsWith("{") || !content.endsWith("}")) {
            return content;
        }
        try {
            JsonNode node = objectMapper.readTree(content);
            if (node instanceof ObjectNode obj && obj.has("fileUrl")) {
                String oldUrl = obj.path("fileUrl").asText("");
                if (oldUrl.contains("documents/")) {
                    obj.put("fileUrl", minioService.refreshPresignedUrlIfNeeded(oldUrl));
                    return objectMapper.writeValueAsString(obj);
                }
            }
        } catch (Exception ignored) {
        }
        return content;
    }

    @Transactional
    public ChatMessageDto saveMessage(ChatMessageDto dto) {
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setSenderId(dto.getSenderId());
        entity.setTargetId(dto.getTargetId());
        entity.setTargetType(dto.getTargetType());
        entity.setContent(dto.getContent());
        entity.setCreatedAt(LocalDateTime.now());

        ChatMessageEntity saved = chatMessageRepository.save(entity);

        dto.setId(saved.getId());
        dto.setCreatedAt(saved.getCreatedAt());
        dto.setContent(refreshAttachmentUrlInContent(saved.getContent()));

        userRepository.findById(dto.getSenderId()).ifPresent(user -> {
            dto.setSenderName(user.getFullname());
            dto.setSenderAvatarUrl(user.getAvatarUrl());
        });

        return dto;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageDto> getMessageHistory(String targetType, UUID targetId) {
        List<ChatMessageEntity> messages = chatMessageRepository.findByTargetTypeAndTargetIdOrderByCreatedAtAsc(targetType, targetId);
        if (messages.isEmpty()) {
            return Collections.emptyList();
        }
        Set<UUID> senderIds = messages.stream()
                .map(ChatMessageEntity::getSenderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, UserEntity> usersById = userRepository.findAllById(senderIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        return messages.stream().map(msg -> {
            ChatMessageDto dto = new ChatMessageDto();
            dto.setId(msg.getId());
            dto.setSenderId(msg.getSenderId());
            dto.setTargetId(msg.getTargetId());
            dto.setTargetType(msg.getTargetType());
            dto.setContent(refreshAttachmentUrlInContent(msg.getContent()));
            dto.setCreatedAt(msg.getCreatedAt());

            UserEntity user = usersById.get(msg.getSenderId());
            if (user != null) {
                dto.setSenderName(user.getFullname());
                dto.setSenderAvatarUrl(user.getAvatarUrl());
            }
            return dto;
        }).collect(Collectors.toList());
    }
}
