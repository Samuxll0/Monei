package com.monei.nlp;

import com.monei.categories.Category;
import com.monei.categories.CategoryType;
import java.util.Objects;

/**
 * Vista liviana de una categoría del usuario para mantener el parser desacoplado de JPA.
 */
public record CategoryCandidate(
        Long id,
        String name,
        CategoryType type,
        boolean isDefault
) {
    public CategoryCandidate {
        Objects.requireNonNull(name, "name no puede ser nulo");
        Objects.requireNonNull(type, "type no puede ser nulo");
    }

    public static CategoryCandidate from(Category category) {
        Objects.requireNonNull(category, "category no puede ser nulo");
        return new CategoryCandidate(
                category.getId(),
                category.getName(),
                category.getType(),
                category.isDefault());
    }
}
