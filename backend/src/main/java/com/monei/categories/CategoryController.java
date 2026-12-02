package com.monei.categories;

import com.monei.auth.CurrentUserProvider;
import com.monei.categories.dto.CategoryResponse;
import com.monei.categories.dto.CreateCategoryRequest;
import com.monei.categories.dto.UpdateCategoryRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints privados para consultar, crear, editar y eliminar categorías del usuario autenticado.
 */
@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final CategoryService categoryService;
    private final CurrentUserProvider currentUserProvider;

    public CategoryController(CategoryService categoryService, CurrentUserProvider currentUserProvider) {
        this.categoryService = categoryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ResponseEntity<List<CategoryResponse>> listCategories(
            @RequestParam(name = "type", required = false) CategoryType type) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(categoryService.listCategories(userId, type));
    }

    @PostMapping
    public ResponseEntity<CategoryResponse> createCategory(
            @RequestBody(required = false) CreateCategoryRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(categoryService.createCategory(userId, request));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<CategoryResponse> updateCategory(
            @PathVariable Long id,
            @RequestBody(required = false) UpdateCategoryRequest request) {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(categoryService.updateCategory(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCategory(
            @PathVariable Long id,
            @RequestParam(name = "reassignTo", required = false) Long reassignTo) {
        Long userId = currentUserProvider.requireUserId();
        categoryService.deleteCategory(userId, id, reassignTo);
        return ResponseEntity.noContent().build();
    }
}
