package com.monei.categories;

import java.util.Collection;
import java.util.Map;

/**
 * Puerto de consulta y reasignación de movimientos asociados a categorías.
 */
public interface CategoryTransactionPort {

    Map<Long, Long> countTransactionsByCategoryId(Long userId);

    long countTransactionsInCategories(Long userId, Collection<Long> categoryIds);

    int reassignTransactions(Long userId, Collection<Long> fromCategoryIds, Long targetCategoryId);
}
