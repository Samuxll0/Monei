package com.monei.categories.dto;

import com.monei.categories.Category;
import com.monei.categories.CategoryType;

/**
 * Representación pública de una categoría del usuario autenticado.
 */
public record CategoryResponse(
        Long id,
        String name,
        CategoryType type,
        String color,
        String icon,
        Long parentId,
        boolean isDefault) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getType(),
                category.getColor(),
                category.getIcon(),
                category.getParentId(),
                category.isDefault());
    }
}
