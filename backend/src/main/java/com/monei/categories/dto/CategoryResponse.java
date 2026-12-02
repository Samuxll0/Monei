package com.monei.categories.dto;

import com.monei.categories.Category;
import com.monei.categories.CategoryType;
import java.util.List;

/**
 * Representación pública de una categoría del usuario autenticado y sus subcategorías.
 */
public record CategoryResponse(
        Long id,
        String name,
        CategoryType type,
        String color,
        String icon,
        Long parentId,
        boolean isDefault,
        long transactionCount,
        List<CategoryResponse> children) {

    public static CategoryResponse from(Category category) {
        return from(category, 0L, List.of());
    }

    public static CategoryResponse from(Category category, long transactionCount) {
        return from(category, transactionCount, List.of());
    }

    public static CategoryResponse from(
            Category category,
            long transactionCount,
            List<CategoryResponse> children) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getType(),
                category.getColor(),
                category.getIcon(),
                category.getParentId(),
                category.isDefault(),
                transactionCount,
                children == null ? List.of() : List.copyOf(children));
    }
}
