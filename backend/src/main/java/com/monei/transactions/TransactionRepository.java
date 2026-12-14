package com.monei.transactions;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Repositorio de movimientos. Todo acceso de usuario debe filtrar por {@code userId}.
 */
public interface TransactionRepository
        extends JpaRepository<Transaction, Long>,
                JpaSpecificationExecutor<Transaction>,
                TransactionRepositoryCustom {

    Optional<Transaction> findByIdAndUserId(Long id, Long userId);

    Optional<Transaction> findFirstByUserIdAndSourceAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(
            Long userId,
            TransactionSource source,
            Instant cutoff);

    @EntityGraph(attributePaths = {"account", "toAccount", "category"})
    Page<Transaction> findAllByUserId(Long userId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"account", "toAccount", "category"})
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);
}
