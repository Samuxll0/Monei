package com.monei.categories;

import java.util.List;

/**
 * Definición constante de las 8 categorías iniciales sembradas al verificar el correo.
 */
public final class DefaultCategories {

    public record Spec(String name, CategoryType type, String color, String icon, boolean isDefault) {
    }

    public static final List<Spec> INITIAL = List.of(
            new Spec("Comida", CategoryType.EXPENSE, "#F97316", "utensils", false),
            new Spec("Transporte", CategoryType.EXPENSE, "#3B82F6", "car", false),
            new Spec("Vivienda", CategoryType.EXPENSE, "#8B5CF6", "home", false),
            new Spec("Salud", CategoryType.EXPENSE, "#EF4444", "heart-pulse", false),
            new Spec("Entretenimiento", CategoryType.EXPENSE, "#EC4899", "film", false),
            new Spec("Otros", CategoryType.EXPENSE, "#64748B", "ellipsis", true),
            new Spec("Salario", CategoryType.INCOME, "#10B981", "briefcase", false),
            new Spec("Otros ingresos", CategoryType.INCOME, "#14B8A6", "wallet", true));

    private DefaultCategories() {
    }
}
