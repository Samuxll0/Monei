package com.monei.categories;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repositorio de categorías. Todo acceso de usuario debe filtrar por {@code userId}.
 */
public interface CategoryRepository extends JpaRepository<Category, Long> {

    boolean existsByUserId(Long userId);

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
}
