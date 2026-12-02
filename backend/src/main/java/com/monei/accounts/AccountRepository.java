package com.monei.accounts;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repositorio de cuentas. Todo acceso de usuario debe filtrar por {@code userId} mediante
 * {@link #findByIdAndUserId(Long, Long)} y nunca exponer {@code findById} sin propietario.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByIdAndUserId(Long id, Long userId);

    List<Account> findAllByUserId(Long userId);

    @Query("""
            SELECT a
            FROM Account a
            WHERE a.userId = :userId
            ORDER BY a.isDefault DESC, a.createdAt ASC, a.id ASC
            """)
    List<Account> findAllByUserIdOrdered(@Param("userId") Long userId);

    @Query("""
            SELECT a
            FROM Account a
            WHERE a.userId = :userId AND a.archived = false
            ORDER BY a.isDefault DESC, a.createdAt ASC, a.id ASC
            """)
    List<Account> findActiveByUserIdOrdered(@Param("userId") Long userId);

    @Query("""
            SELECT a
            FROM Account a
            WHERE a.userId = :userId AND a.archived = false
            ORDER BY a.createdAt ASC, a.id ASC
            """)
    List<Account> findActiveByUserIdOrderByOldest(@Param("userId") Long userId);

    boolean existsByUserIdAndArchivedFalseAndNameIgnoreCase(Long userId, String name);

    boolean existsByUserIdAndArchivedFalseAndNameIgnoreCaseAndIdNot(Long userId, String name, Long id);

    boolean existsByUserIdAndArchivedFalse(Long userId);
}
