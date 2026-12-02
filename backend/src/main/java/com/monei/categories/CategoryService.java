package com.monei.categories;

import com.monei.categories.dto.CategoryResponse;
import com.monei.categories.dto.CreateCategoryRequest;
import com.monei.common.error.ApiException;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de consulta y creación de categorías y subcategorías del usuario autenticado.
 */
@Service
public class CategoryService {

    private static final int MAX_NAME_LENGTH = 40;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;

    public CategoryService(CategoryRepository categoryRepository, UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(Long userId, CategoryType type) {
        verifyActiveUser(userId);

        List<Category> categories = type != null
                ? categoryRepository.findAllByUserIdAndTypeOrdered(userId, type)
                : categoryRepository.findAllByUserIdOrdered(userId);

        Map<Long, List<CategoryResponse>> childrenByParentId = new LinkedHashMap<>();
        for (Category category : categories) {
            if (category.getParentId() != null) {
                childrenByParentId
                        .computeIfAbsent(category.getParentId(), ignored -> new ArrayList<>())
                        .add(CategoryResponse.from(category));
            }
        }

        return categories.stream()
                .filter(category -> category.getParentId() == null)
                .map(root -> CategoryResponse.from(
                        root,
                        childrenByParentId.getOrDefault(root.getId(), List.of())))
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(Long userId, CreateCategoryRequest request) {
        verifyActiveUser(userId);

        if (request == null) {
            throw validationError("Revisa los datos enviados.");
        }

        String trimmedName = normalizeAndValidateName(request.name());
        String uniquenessKey = normalizeForUniqueness(trimmedName);

        if (request.parentId() != null) {
            return createSubcategory(userId, request, trimmedName, uniquenessKey);
        }

        CategoryType type = request.type();
        if (type == null) {
            throw validationError("type: El tipo de categoría es obligatorio.");
        }

        String normalizedColor = resolveColor(request.color(), null);
        String normalizedIcon = resolveIcon(request.icon(), null);

        boolean duplicateExists = categoryRepository.findAllByUserIdAndTypeOrdered(userId, type).stream()
                .filter(existing -> existing.getParentId() == null)
                .map(Category::getName)
                .map(CategoryService::normalizeForUniqueness)
                .anyMatch(uniquenessKey::equals);

        if (duplicateExists) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CATEGORY_NAME_ALREADY_EXISTS",
                    "Ya tienes una categoría con ese nombre en este tipo. Elige otro nombre.");
        }

        Category category = new Category(
                userId,
                trimmedName,
                type,
                normalizedColor,
                normalizedIcon,
                null,
                false);
        Category saved = categoryRepository.save(category);
        return CategoryResponse.from(saved);
    }

    private CategoryResponse createSubcategory(
            Long userId,
            CreateCategoryRequest request,
            String trimmedName,
            String uniquenessKey) {
        Category parent = categoryRepository.findByIdAndUserId(request.parentId(), userId)
                .orElseThrow(() -> ApiException.notFound("Categoría padre no encontrada."));

        if (parent.getParentId() != null) {
            throw validationError("parentId: No se pueden crear subcategorías dentro de otra subcategoría.");
        }

        if (request.type() != null && request.type() != parent.getType()) {
            throw validationError("type: La subcategoría hereda el tipo de su categoría padre.");
        }

        String resolvedColor = resolveColor(request.color(), parent.getColor());
        String resolvedIcon = resolveIcon(request.icon(), parent.getIcon());

        boolean duplicateExists = categoryRepository
                .findAllByUserIdAndParentIdOrdered(userId, parent.getId())
                .stream()
                .map(Category::getName)
                .map(CategoryService::normalizeForUniqueness)
                .anyMatch(uniquenessKey::equals);

        if (duplicateExists) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CATEGORY_NAME_ALREADY_EXISTS",
                    "Ya tienes una subcategoría con ese nombre en esta categoría. Elige otro nombre.");
        }

        Category subcategory = new Category(
                userId,
                trimmedName,
                parent.getType(),
                resolvedColor,
                resolvedIcon,
                parent.getId(),
                false);
        Category saved = categoryRepository.save(subcategory);
        return CategoryResponse.from(saved);
    }

    private static String resolveColor(String rawColor, String fallbackColor) {
        if (fallbackColor != null && (rawColor == null || rawColor.isBlank())) {
            return fallbackColor;
        }
        String normalized = CategoryCatalog.normalizeColor(rawColor);
        if (!CategoryCatalog.isAllowedColor(normalized)) {
            throw validationError("color: Selecciona un color válido de la paleta permitida.");
        }
        return normalized;
    }

    private static String resolveIcon(String rawIcon, String fallbackIcon) {
        if (fallbackIcon != null && (rawIcon == null || rawIcon.isBlank())) {
            return fallbackIcon;
        }
        String normalized = CategoryCatalog.normalizeIcon(rawIcon);
        if (!CategoryCatalog.isAllowedIcon(normalized)) {
            throw validationError("icon: Selecciona un ícono válido de la lista permitida.");
        }
        return normalized;
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }

    private static String normalizeAndValidateName(String rawName) {
        String trimmed = rawName == null ? "" : rawName.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw validationError("name: El nombre debe tener entre 1 y 40 caracteres.");
        }
        return trimmed;
    }

    private static String normalizeForUniqueness(String name) {
        String trimmed = name == null ? "" : name.trim();
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static ApiException validationError(String detail) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Revisa los datos enviados.",
                List.of(detail));
    }
}
