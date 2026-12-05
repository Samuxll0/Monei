package com.monei.categories;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repositorio de categorías. Todo acceso de usuario debe filtrar por {@code userId}.
 */
public interface CategoryRepository extends JpaRepository<Category, Long> {

    boolean existsByUserId(Long userId);

    Optional<Category> findByIdAndUserId(Long id, Long userId);

    List<Category> findAllByUserId(Long userId);

    @Query("""
            SELECT c
            FROM Category c
            WHERE c.userId = :userId
            ORDER BY c.type ASC, c.isDefault ASC, c.id ASC
            """)
    List<Category> findAllByUserIdOrdered(@Param("userId") Long userId);

    @Query("""
            SELECT c
            FROM Category c
            WHERE c.userId = :userId AND c.type = :type
            ORDER BY c.isDefault ASC, c.id ASC
            """)
    List<Category> findAllByUserIdAndTypeOrdered(
            @Param("userId") Long userId,
            @Param("type") CategoryType type);

    @Query("""
            SELECT c
            FROM Category c
            WHERE c.userId = :userId AND c.parentId = :parentId
            ORDER BY c.id ASC
            """)
    List<Category> findAllByUserIdAndParentIdOrdered(
            @Param("userId") Long userId,
            @Param("parentId") Long parentId);

    @Query("""
            SELECT c.id
            FROM Category c
            WHERE c.userId = :userId
              AND (c.id IN :categoryIds OR c.parentId IN :categoryIds)
            """)
    List<Long> findIdsWithChildrenByUserId(
            @Param("userId") Long userId,
            @Param("categoryIds") Collection<Long> categoryIds);
}
