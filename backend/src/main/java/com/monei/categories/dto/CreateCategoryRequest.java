package com.monei.categories.dto;

import com.monei.categories.CategoryType;

/**
 * Solicitud de creación de una categoría o subcategoría para el usuario autenticado.
 */
public record CreateCategoryRequest(
        String name,
        CategoryType type,
        String color,
        String icon,
        Long parentId) {

    public CreateCategoryRequest(String name, CategoryType type, String color, String icon) {
        this(name, type, color, icon, null);
    }
}
