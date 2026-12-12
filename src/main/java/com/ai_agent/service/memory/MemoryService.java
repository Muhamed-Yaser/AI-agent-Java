
package com.ai_agent.service.memory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class MemoryService {

    private static final int CONTEXT_LIMIT = 20;

    private static final TypeReference<Map<String, Object>> MESSAGE_TYPE =
            new TypeReference<>() {};

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public MemoryService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public List<Map<String, Object>> loadRecentContext(String sessionId) {

        if (sessionId == null || sessionId.isBlank()) {
            return List.of();
        }

        String sql = """
                SELECT cm.payload
                FROM conversation_messages cm
                JOIN conversations c ON c.id = cm.conversation_id
                WHERE c.session_id = ?
                ORDER BY cm.id ASC
                """;

        List<Map<String, Object>> fullHistory = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> parsePayload(rs.getString("payload")),
                sessionId
        );

        return sliceSafeWindow(fullHistory);
    }

    @Transactional
    public void appendMessages(
            String sessionId,
            List<Map<String, Object>> newMessages
    ) {

        if (sessionId == null || sessionId.isBlank()
                || newMessages == null || newMessages.isEmpty()) {
            return;
        }

        jdbcTemplate.update(
                """
                INSERT INTO conversations (session_id)
                VALUES (?)
                ON DUPLICATE KEY UPDATE session_id = session_id
                """,
                sessionId
        );

        Long conversationId = jdbcTemplate.queryForObject(
                "SELECT id FROM conversations WHERE session_id = ?",
                Long.class,
                sessionId
        );

        if (conversationId == null) {
            throw new IllegalStateException(
                    "Failed to retrieve conversation ID"
            );
        }

        for (Map<String, Object> message : newMessages) {

            if (message == null || message.get("role") == null) {
                throw new IllegalArgumentException(
                        "Message and role cannot be null"
                );
            }

            jdbcTemplate.update(
                    """
                    INSERT INTO conversation_messages
                    (conversation_id, payload)
                    VALUES (?, ?)
                    """,
                    conversationId,
                    serializePayload(message)
            );
        }
    }

    private List<Map<String, Object>> sliceSafeWindow(
            List<Map<String, Object>> history
    ) {

        if (history.isEmpty()) {
            return List.of();
        }

        int fromIndex = Math.max(
                0,
                history.size() - CONTEXT_LIMIT
        );

        List<Map<String, Object>> window =
                history.subList(fromIndex, history.size());

        int firstUserIndex = -1;

        for (int i = 0; i < window.size(); i++) {

            if ("user".equals(window.get(i).get("role"))) {
                firstUserIndex = i;
                break;
            }
        }

        if (firstUserIndex == -1) {
            return List.of();
        }

        return List.copyOf(
                window.subList(firstUserIndex, window.size())
        );
    }

    private Map<String, Object> parsePayload(String json) {

        try {
            return objectMapper.readValue(
                    json,
                    MESSAGE_TYPE
            );
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to parse stored message payload",
                    ex
            );
        }
    }

    private String serializePayload(Map<String, Object> message) {

        try {
            return objectMapper.writeValueAsString(message);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to serialize message payload",
                    ex
            );
        }
    }
}
