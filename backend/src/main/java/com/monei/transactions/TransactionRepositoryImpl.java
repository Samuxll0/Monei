package com.monei.transactions;

import com.monei.transactions.dto.TransactionTotalsResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import org.springframework.data.jpa.domain.Specification;

/**
 * Implementación Criteria API para calcular ingresos, gastos y neto de todo el conjunto filtrado
 * excluyendo transferencias (RN-04).
 */
public class TransactionRepositoryImpl implements TransactionRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public TransactionTotalsResponse calculateTotals(Specification<Transaction> spec) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<Transaction> root = query.from(Transaction.class);
        if (spec != null) {
            Predicate predicate = spec.toPredicate(root, query, cb);
            if (predicate != null) {
                query.where(predicate);
            }
        }

        Expression<BigDecimal> zero = cb.literal(BigDecimal.ZERO);
        Expression<BigDecimal> incomeCase = cb.<BigDecimal>selectCase()
                .when(cb.equal(root.get("type"), TransactionType.INCOME), root.get("amount"))
                .otherwise(zero);
        Expression<BigDecimal> expenseCase = cb.<BigDecimal>selectCase()
                .when(cb.equal(root.get("type"), TransactionType.EXPENSE), root.get("amount"))
                .otherwise(zero);

        query.multiselect(
                cb.sum(incomeCase).alias("income"),
                cb.sum(expenseCase).alias("expense"));

        Tuple tuple = entityManager.createQuery(query).getSingleResult();
        return TransactionTotalsResponse.of(
                tuple.get("income", BigDecimal.class),
                tuple.get("expense", BigDecimal.class));
    }
}
