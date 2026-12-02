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
        List<CategoryResponse> children) {

    public static CategoryResponse from(Category category) {
        return from(category, List.of());
    }

    public static CategoryResponse from(Category category, List<CategoryResponse> children) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getType(),
                category.getColor(),
                category.getIcon(),
                category.getParentId(),
                category.isDefault(),
                children == null ? List.of() : List.copyOf(children));
    }
}
