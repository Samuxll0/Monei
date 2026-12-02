package com.monei.categories.dto;

import com.monei.categories.CategoryType;

/**
 * Solicitud de creación de una categoría personalizada para el usuario autenticado.
 */
public record CreateCategoryRequest(
        String name,
        CategoryType type,
        String color,
        String icon) {
}
