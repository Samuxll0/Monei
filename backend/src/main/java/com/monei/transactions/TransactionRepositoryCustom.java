package com.monei.transactions;

import com.monei.transactions.dto.TransactionTotalsResponse;
import org.springframework.data.jpa.domain.Specification;

/**
 * Extensión personalizada para calcular totales agregados con la misma {@link Specification} del listado.
 */
public interface TransactionRepositoryCustom {

    TransactionTotalsResponse calculateTotals(Specification<Transaction> spec);
}
