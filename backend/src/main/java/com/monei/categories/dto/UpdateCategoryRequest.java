package com.monei.categories.dto;

/**
 * Solicitud parcial para editar nombre, color o ícono de una categoría.
 */
public record UpdateCategoryRequest(
        String name,
        String color,
        String icon) {
}
