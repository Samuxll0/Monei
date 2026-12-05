package com.monei.transactions;

import com.monei.tags.Tag;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import org.hibernate.annotations.Immutable;

/**
 * Mapeo JPA de solo lectura sobre {@code transaction_tags} para construir subconsultas
 * {@code EXISTS} en búsquedas dinámicas sin acoplar colecciones mutables a {@link Transaction}.
 */
@Entity
@Immutable
@Table(name = "transaction_tags")
@IdClass(TransactionTagEntry.TransactionTagId.class)
public class TransactionTagEntry {

    @Id
    @Column(name = "transaction_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long transactionId;

    @Id
    @Column(name = "tag_id", nullable = false, columnDefinition = "BIGINT UNSIGNED")
    private Long tagId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tag_id", insertable = false, updatable = false)
    private Tag tag;

    protected TransactionTagEntry() {
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public Long getTagId() {
        return tagId;
    }

    public Tag getTag() {
        return tag;
    }

    public static class TransactionTagId implements Serializable {

        private Long transactionId;
        private Long tagId;

        public TransactionTagId() {
        }

        public TransactionTagId(Long transactionId, Long tagId) {
            this.transactionId = transactionId;
            this.tagId = tagId;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof TransactionTagId that)) {
                return false;
            }
            return Objects.equals(transactionId, that.transactionId)
                    && Objects.equals(tagId, that.tagId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(transactionId, tagId);
        }
    }
}
