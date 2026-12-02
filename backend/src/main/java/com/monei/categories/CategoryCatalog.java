package com.monei.categories;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Catálogo cerrado de colores hex e íconos Lucide permitidos para categorías.
 */
public final class CategoryCatalog {

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-F]{6}$");

    public static final List<String> ALLOWED_COLORS = List.of(
            "#F97316",
            "#3B82F6",
            "#8B5CF6",
            "#EF4444",
            "#EC4899",
            "#64748B",
            "#10B981",
            "#14B8A6",
            "#D97706",
            "#0284C7",
            "#4F46E5",
            "#16A34A");

    private static final Set<String> ALLOWED_COLORS_SET = Set.copyOf(ALLOWED_COLORS);

    public static final List<String> ALLOWED_ICONS = List.of(
            "utensils",
            "car",
            "home",
            "heart-pulse",
            "film",
            "ellipsis",
            "briefcase",
            "wallet",
            "coffee",
            "shopping-bag",
            "graduation-cap",
            "plane",
            "gift",
            "dumbbell",
            "smartphone",
            "piggy-bank");

    private static final Set<String> ALLOWED_ICONS_SET = Set.copyOf(ALLOWED_ICONS);

    private CategoryCatalog() {
    }

    public static String normalizeColor(String rawColor) {
        return rawColor == null ? null : rawColor.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isAllowedColor(String normalizedColor) {
        return normalizedColor != null
                && HEX_COLOR_PATTERN.matcher(normalizedColor).matches()
                && ALLOWED_COLORS_SET.contains(normalizedColor);
    }

    public static String normalizeIcon(String rawIcon) {
        return rawIcon == null ? null : rawIcon.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isAllowedIcon(String normalizedIcon) {
        return normalizedIcon != null && ALLOWED_ICONS_SET.contains(normalizedIcon);
    }
}
