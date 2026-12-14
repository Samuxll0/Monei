package com.monei.whatsapp;

import com.monei.nlp.ParsedTransaction;
import com.monei.transactions.Transaction;
import com.monei.transactions.TransactionRepository;
import com.monei.transactions.TransactionService;
import com.monei.transactions.TransactionSource;
import com.monei.transactions.dto.CreateTransactionRequest;
import com.monei.transactions.dto.TransactionResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste y deshace atómicamente movimientos originados en WhatsApp junto con su trazabilidad en
 * {@code whatsapp_messages} usando {@link TransactionService}.
 */
@Component
public class WhatsAppTransactionRecorder {

    private final TransactionService transactionService;
    private final TransactionRepository transactionRepository;
    private final WhatsAppMessageRepository messageRepository;

    public WhatsAppTransactionRecorder(
            TransactionService transactionService,
            TransactionRepository transactionRepository,
            WhatsAppMessageRepository messageRepository) {
        this.transactionService = transactionService;
        this.transactionRepository = transactionRepository;
        this.messageRepository = messageRepository;
    }

    @Transactional
    public TransactionResponse recordTransaction(Long userId, String messageId, ParsedTransaction parsed) {
        CreateTransactionRequest request = new CreateTransactionRequest(
                parsed.type(),
                parsed.amount(),
                parsed.account().id(),
                null,
                parsed.category().id(),
                parsed.occurredOn(),
                parsed.note(),
                List.of());

        TransactionResponse created = transactionService.createTransaction(
                userId,
                request,
                TransactionSource.WHATSAPP);

        recordMessageMetadata(messageId, userId, created.id());
        return created;
    }

    @Transactional
    public Optional<TransactionResponse> undoLastWhatsAppTransaction(Long userId, String messageId, Instant cutoff) {
        Optional<Transaction> lastWhatsAppTx = transactionRepository
                .findFirstByUserIdAndSourceAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(
                        userId,
                        TransactionSource.WHATSAPP,
                        cutoff);
        if (lastWhatsAppTx.isEmpty()) {
            recordMessageMetadata(messageId, userId, null);
            return Optional.empty();
        }

        Long txId = lastWhatsAppTx.get().getId();
        TransactionResponse details = transactionService.getTransactionById(userId, txId);
        transactionService.deleteTransaction(userId, txId);
        recordMessageMetadata(messageId, userId, null);
        return Optional.of(details);
    }

    @Transactional
    public void recordNonTransactionalMessage(Long userId, String messageId) {
        recordMessageMetadata(messageId, userId, null);
    }

    private void recordMessageMetadata(String messageId, Long userId, Long transactionId) {
        if (messageId == null || messageId.isBlank()) {
            return;
        }
        messageRepository.findByMessageId(messageId).ifPresent(msg -> {
            msg.recordProcessingOutcome(userId, transactionId);
            messageRepository.save(msg);
        });
    }
}
