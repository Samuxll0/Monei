package com.monei.transactions;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

/**
 * Construcción de consultas dinámicas ({@link Specification}) sobre {@link Transaction}
 * aislando siempre por {@code userId}.
 */
public final class TransactionSpecifications {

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

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
