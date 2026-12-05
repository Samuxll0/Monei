package com.monei.tags;

import com.monei.common.error.ApiException;
import com.monei.tags.dto.TagResponse;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de autocompletado y asociación de etiquetas privadas a movimientos.
 */
@Service
public class TagService {

    private final TagRepository tagRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    public TagService(
            TagRepository tagRepository,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate) {
        this.tagRepository = tagRepository;
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTags(Long userId, String query) {
        verifyActiveUser(userId);

        List<Tag> allUserTags = tagRepository.findAllByUserIdOrderByNameAsc(userId);
        if (query == null || query.isBlank()) {
            return allUserTags.stream().map(TagResponse::from).toList();
        }

        String queryKey = TagNormalizer.comparisonKey(query);
        if (queryKey.isEmpty()) {
            return allUserTags.stream().map(TagResponse::from).toList();
        }

        return allUserTags.stream()
                .filter(tag -> TagNormalizer.comparisonKey(tag.getName()).contains(queryKey))
                .map(TagResponse::from)
                .toList();
    }

    @Transactional
    public List<TagResponse> attachTagsToTransaction(
            Long userId,
            Long transactionId,
            List<String> rawTags) {
        verifyActiveUser(userId);
        verifyTransactionOwnership(userId, transactionId);

        jdbcTemplate.update("DELETE FROM transaction_tags WHERE transaction_id = ?", transactionId);

        if (rawTags == null || rawTags.isEmpty()) {
            return List.of();
        }

        Map<String, String> normalizedByKey = new LinkedHashMap<>();
        for (String rawTag : rawTags) {
            String normalized = TagNormalizer.normalize(rawTag);
            if (normalized.isEmpty() || normalized.length() > TagNormalizer.MAX_TAG_LENGTH) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "VALIDATION_ERROR",
                        "Revisa los datos enviados.",
                        List.of("tags: Cada etiqueta debe tener entre 1 y 30 caracteres."));
            }
            String key = TagNormalizer.comparisonKey(normalized);
            normalizedByKey.putIfAbsent(key, normalized);
        }

        if (normalizedByKey.size() > TagNormalizer.MAX_TAGS_PER_TRANSACTION) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Revisa los datos enviados.",
                    List.of("tags: Un movimiento puede tener máximo 10 etiquetas."));
        }

        Map<String, Tag> existingByKey = indexUserTagsByComparisonKey(userId);
        List<TagResponse> attached = new ArrayList<>(normalizedByKey.size());

        for (Map.Entry<String, String> entry : normalizedByKey.entrySet()) {
            Tag tag = existingByKey.get(entry.getKey());
            if (tag == null) {
                tag = createOrReuseTag(userId, entry.getValue(), entry.getKey());
                existingByKey.put(entry.getKey(), tag);
            }
            jdbcTemplate.update(
                    "INSERT INTO transaction_tags (transaction_id, tag_id) VALUES (?, ?)",
                    transactionId,
                    tag.getId());
            attached.add(TagResponse.from(tag));
        }

        return attached;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> getTagsForTransaction(Long userId, Long transactionId) {
        verifyActiveUser(userId);
        verifyTransactionOwnership(userId, transactionId);

        return jdbcTemplate.query(
                """
                SELECT t.id, t.name
                FROM transaction_tags tt
                JOIN tags t ON t.id = tt.tag_id
                WHERE tt.transaction_id = ? AND t.user_id = ?
                ORDER BY t.name ASC
                """,
                (rs, rowNum) -> new TagResponse(rs.getLong("id"), rs.getString("name")),
                transactionId,
                userId);
    }

    /**
     * Carga en una sola consulta SQL todas las etiquetas asociadas a una página de movimientos
     * pertenecientes al usuario autenticado (evita consultas N+1).
     */
    @Transactional(readOnly = true)
    public Map<Long, List<TagResponse>> getTagsForTransactions(
            Long userId,
            Collection<Long> transactionIds) {
        if (transactionIds == null || transactionIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = transactionIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }

        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        String sql = """
                SELECT tt.transaction_id, t.id, t.name
                FROM transaction_tags tt
                JOIN transactions tx ON tx.id = tt.transaction_id
                JOIN tags t ON t.id = tt.tag_id
                WHERE tt.transaction_id IN (%s) AND tx.user_id = ? AND t.user_id = ?
                ORDER BY tt.transaction_id ASC, t.name ASC
                """.formatted(placeholders);

        Object[] params = new Object[ids.size() + 2];
        for (int i = 0; i < ids.size(); i++) {
            params[i] = ids.get(i);
        }
        params[ids.size()] = userId;
        params[ids.size() + 1] = userId;

        Map<Long, List<TagResponse>> tagsByTransactionId = new LinkedHashMap<>();
        jdbcTemplate.query(sql, rs -> {
            long txId = rs.getLong("transaction_id");
            TagResponse tag = new TagResponse(rs.getLong("id"), rs.getString("name"));
            tagsByTransactionId.computeIfAbsent(txId, ignored -> new ArrayList<>()).add(tag);
        }, params);
        return tagsByTransactionId;
    }

    private Tag createOrReuseTag(Long userId, String normalizedName, String comparisonKey) {
        try {
            return tagRepository.saveAndFlush(new Tag(userId, normalizedName));
        } catch (DataIntegrityViolationException ex) {
            Tag concurrent = indexUserTagsByComparisonKey(userId).get(comparisonKey);
            if (concurrent != null) {
                return concurrent;
            }
            throw ex;
        }
    }

    private Map<String, Tag> indexUserTagsByComparisonKey(Long userId) {
        Map<String, Tag> map = new LinkedHashMap<>();
        for (Tag tag : tagRepository.findAllByUserIdOrderByNameAsc(userId)) {
            map.putIfAbsent(TagNormalizer.comparisonKey(tag.getName()), tag);
        }
        return map;
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }

    private void verifyTransactionOwnership(Long userId, Long transactionId) {
        if (transactionId == null) {
            throw ApiException.notFound("Movimiento no encontrado.");
        }
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE id = ? AND user_id = ?",
                Integer.class,
                transactionId,
                userId);
        if (count == null || count == 0) {
            throw ApiException.notFound("Movimiento no encontrado.");
        }
    }
}
