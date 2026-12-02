package com.monei.categories;

import com.monei.categories.dto.CategoryResponse;
import com.monei.categories.dto.CreateCategoryRequest;
import com.monei.categories.dto.UpdateCategoryRequest;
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
 * Casos de uso de consulta, creación, edición y eliminación de categorías y subcategorías.
 */
@Service
public class CategoryService {

    private static final int MAX_NAME_LENGTH = 40;
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");

    private final CategoryRepository categoryRepository;
    private final CategoryTransactionPort categoryTransactionPort;
    private final UserRepository userRepository;

    public CategoryService(
            CategoryRepository categoryRepository,
            CategoryTransactionPort categoryTransactionPort,
            UserRepository userRepository) {
        this.categoryRepository = categoryRepository;
        this.categoryTransactionPort = categoryTransactionPort;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories(Long userId, CategoryType type) {
        verifyActiveUser(userId);

        List<Category> categories = type != null
                ? categoryRepository.findAllByUserIdAndTypeOrdered(userId, type)
                : categoryRepository.findAllByUserIdOrdered(userId);
        Map<Long, Long> directCounts = categoryTransactionPort.countTransactionsByCategoryId(userId);

        Map<Long, List<CategoryResponse>> childrenByParentId = new LinkedHashMap<>();
        for (Category category : categories) {
            if (category.getParentId() != null) {
                long directCount = directCounts.getOrDefault(category.getId(), 0L);
                childrenByParentId
                        .computeIfAbsent(category.getParentId(), ignored -> new ArrayList<>())
                        .add(CategoryResponse.from(category, directCount));
            }
        }

        return categories.stream()
                .filter(category -> category.getParentId() == null)
                .map(root -> {
                    List<CategoryResponse> children =
                            childrenByParentId.getOrDefault(root.getId(), List.of());
                    long totalCount = directCounts.getOrDefault(root.getId(), 0L)
                            + children.stream().mapToLong(CategoryResponse::transactionCount).sum();
                    return CategoryResponse.from(root, totalCount, children);
                })
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(Long userId, CreateCategoryRequest request) {
        verifyActiveUser(userId);

        if (request == null) {
            throw validationError("Revisa los datos enviados.");
        }

        String trimmedName = normalizeAndValidateName(request.name());

        if (request.parentId() != null) {
            return createSubcategory(userId, request, trimmedName);
        }

        CategoryType type = request.type();
        if (type == null) {
            throw validationError("type: El tipo de categoría es obligatorio.");
        }

        String normalizedColor = resolveColor(request.color(), null);
        String normalizedIcon = resolveIcon(request.icon(), null);

        if (hasDuplicateRootName(userId, type, trimmedName, null)) {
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

    @Transactional
    public CategoryResponse updateCategory(Long userId, Long categoryId, UpdateCategoryRequest request) {
        verifyActiveUser(userId);

        if (request == null || (request.name() == null && request.color() == null && request.icon() == null)) {
            throw validationError("Debes indicar al menos un campo para actualizar.");
        }

        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> ApiException.notFound("Categoría no encontrada."));

        String nextName = category.getName();
        if (request.name() != null) {
            String trimmedName = normalizeAndValidateName(request.name());
            if (category.getParentId() == null) {
                if (hasDuplicateRootName(userId, category.getType(), trimmedName, category.getId())) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "CATEGORY_NAME_ALREADY_EXISTS",
                            "Ya tienes una categoría con ese nombre en este tipo. Elige otro nombre.");
                }
            } else if (hasDuplicateSubcategoryName(userId, category.getParentId(), trimmedName, category.getId())) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "CATEGORY_NAME_ALREADY_EXISTS",
                        "Ya tienes una subcategoría con ese nombre en esta categoría. Elige otro nombre.");
            }
            nextName = trimmedName;
        }

        String nextColor = request.color() != null
                ? resolveColor(request.color(), null)
                : category.getColor();
        String nextIcon = request.icon() != null
                ? resolveIcon(request.icon(), null)
                : category.getIcon();

        category.updateDetails(nextName, nextColor, nextIcon);
        Category saved = categoryRepository.save(category);

        if (saved.getParentId() != null) {
            long count = categoryTransactionPort.countTransactionsInCategories(userId, List.of(saved.getId()));
            return CategoryResponse.from(saved, count);
        }

        Map<Long, Long> directCounts = categoryTransactionPort.countTransactionsByCategoryId(userId);
        List<CategoryResponse> children = categoryRepository
                .findAllByUserIdAndParentIdOrdered(userId, saved.getId())
                .stream()
                .map(child -> CategoryResponse.from(child, directCounts.getOrDefault(child.getId(), 0L)))
                .toList();
        long totalCount = directCounts.getOrDefault(saved.getId(), 0L)
                + children.stream().mapToLong(CategoryResponse::transactionCount).sum();
        return CategoryResponse.from(saved, totalCount, children);
    }

    @Transactional
    public void deleteCategory(Long userId, Long categoryId, Long reassignTo) {
        verifyActiveUser(userId);

        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> ApiException.notFound("Categoría no encontrada."));

        if (category.isDefault()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CATEGORY_PROTECTED",
                    "Esta categoría está protegida y no se puede eliminar.");
        }

        List<Category> children = category.getParentId() == null
                ? categoryRepository.findAllByUserIdAndParentIdOrdered(userId, category.getId())
                : List.of();

        List<Long> affectedIds = new ArrayList<>(1 + children.size());
        affectedIds.add(category.getId());
        for (Category child : children) {
            affectedIds.add(child.getId());
        }

        long affectedTransactions = categoryTransactionPort.countTransactionsInCategories(userId, affectedIds);
        if (affectedTransactions > 0 && reassignTo == null) {
            String message = affectedTransactions == 1
                    ? "Esta categoría tiene 1 movimiento asociado. Elige una categoría destino para reasignarlo antes de eliminar."
                    : "Esta categoría tiene " + affectedTransactions
                            + " movimientos asociados. Elige una categoría destino para reasignarlos antes de eliminar.";
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CATEGORY_HAS_TRANSACTIONS",
                    message,
                    List.of("transactionCount: " + affectedTransactions));
        }

        if (reassignTo != null) {
            Category target = categoryRepository.findByIdAndUserId(reassignTo, userId)
                    .orElseThrow(() -> ApiException.notFound("Categoría destino no encontrada."));

            if (affectedIds.contains(target.getId())) {
                throw validationError(
                        "reassignTo: La categoría destino no puede ser la misma categoría ni una de sus subcategorías.");
            }
            if (target.getType() != category.getType()) {
                throw validationError("reassignTo: La categoría destino debe ser del mismo tipo.");
            }

            if (affectedTransactions > 0) {
                categoryTransactionPort.reassignTransactions(userId, affectedIds, target.getId());
            }
            // Nota para futuras épicas: aquí mismo se reasignarán recurring_transactions (Épica 12)
            // hacia target.getId() antes de eliminar la categoría.
        }

        // Nota para futuras épicas: al existir budgets (Épica 13), eliminar aquí los presupuestos
        // asociados a affectedIds dentro de la misma transacción.
        if (!children.isEmpty()) {
            categoryRepository.deleteAll(children);
        }
        categoryRepository.delete(category);
        categoryRepository.flush();
    }

    private CategoryResponse createSubcategory(
            Long userId,
            CreateCategoryRequest request,
            String trimmedName) {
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

        if (hasDuplicateSubcategoryName(userId, parent.getId(), trimmedName, null)) {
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

    private boolean hasDuplicateRootName(
            Long userId,
            CategoryType type,
            String trimmedName,
            Long excludedCategoryId) {
        String uniquenessKey = normalizeForUniqueness(trimmedName);
        return categoryRepository.findAllByUserIdAndTypeOrdered(userId, type).stream()
                .filter(existing -> existing.getParentId() == null)
                .filter(existing -> excludedCategoryId == null || !existing.getId().equals(excludedCategoryId))
                .map(Category::getName)
                .map(CategoryService::normalizeForUniqueness)
                .anyMatch(uniquenessKey::equals);
    }

    private boolean hasDuplicateSubcategoryName(
            Long userId,
            Long parentId,
            String trimmedName,
            Long excludedCategoryId) {
        String uniquenessKey = normalizeForUniqueness(trimmedName);
        return categoryRepository.findAllByUserIdAndParentIdOrdered(userId, parentId).stream()
                .filter(existing -> excludedCategoryId == null || !existing.getId().equals(excludedCategoryId))
                .map(Category::getName)
                .map(CategoryService::normalizeForUniqueness)
                .anyMatch(uniquenessKey::equals);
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
