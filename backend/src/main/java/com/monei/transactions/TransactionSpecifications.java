package com.monei.transactions;

import com.monei.tags.Tag;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/**
 * Construcción de consultas dinámicas ({@link Specification}) sobre {@link Transaction}
 * aislando siempre por {@code userId}.
 */
public final class TransactionSpecifications {

    private static final char LIKE_ESCAPE_CHAR = '!';

    private TransactionSpecifications() {
    }

    public static Specification<Transaction> build(
            Long userId,
            TransactionFilter filter,
            List<Long> expandedCategoryIds,
            boolean categoryFilterRequested) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("userId"), userId));

            if (filter.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredOn"), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredOn"), filter.to()));
            }
            if (filter.type() != null) {
                predicates.add(cb.equal(root.get("type"), filter.type()));
            }
            if (categoryFilterRequested) {
                if (expandedCategoryIds == null || expandedCategoryIds.isEmpty()) {
                    predicates.add(cb.disjunction());
                } else {
                    predicates.add(root.get("categoryId").in(expandedCategoryIds));
                }
            }
            if (filter.accountIds() != null && !filter.accountIds().isEmpty()) {
                predicates.add(cb.or(
                        root.get("accountId").in(filter.accountIds()),
                        root.get("toAccountId").in(filter.accountIds())));
            }
            if (filter.minAmount() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("amount"), filter.minAmount()));
            }
            if (filter.maxAmount() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("amount"), filter.maxAmount()));
            }
            if (query != null && filter.q() != null && !filter.q().isBlank()) {
                List<String> words = Arrays.stream(filter.q().trim().split("\\s+"))
                        .filter(token -> !token.isEmpty())
                        .distinct()
                        .toList();
                for (String word : words) {
                    String pattern = "%" + escapeLikePattern(word) + "%";
                    Predicate noteMatch = cb.like(root.get("note"), pattern, LIKE_ESCAPE_CHAR);

                    Subquery<Long> tagSubquery = query.subquery(Long.class);
                    Root<TransactionTagEntry> txTagRoot = tagSubquery.from(TransactionTagEntry.class);
                    Join<TransactionTagEntry, Tag> tagJoin = txTagRoot.join("tag");
                    tagSubquery.select(cb.literal(1L))
                            .where(
                                    cb.equal(txTagRoot.get("transactionId"), root.get("id")),
                                    cb.equal(tagJoin.get("userId"), userId),
                                    cb.like(tagJoin.get("name"), pattern, LIKE_ESCAPE_CHAR));

                    predicates.add(cb.or(noteMatch, cb.exists(tagSubquery)));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLikePattern(String token) {
        return token
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
    }
}
