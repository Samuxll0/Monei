package com.monei.whatsapp;

import com.monei.nlp.ParsedTransaction;
import com.monei.transactions.TransactionService;
import com.monei.transactions.TransactionSource;
import com.monei.transactions.dto.CreateTransactionRequest;
import com.monei.transactions.dto.TransactionResponse;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste atómicamente un movimiento originado en WhatsApp junto con su trazabilidad en
 * {@code whatsapp_messages} usando {@link TransactionService}.
 */
@Component
public class WhatsAppTransactionRecorder {

    private final TransactionService transactionService;
    private final WhatsAppMessageRepository messageRepository;

    public WhatsAppTransactionRecorder(
            TransactionService transactionService,
            WhatsAppMessageRepository messageRepository) {
        this.transactionService = transactionService;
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

        if (messageId != null && !messageId.isBlank()) {
            messageRepository.findByMessageId(messageId).ifPresent(msg -> {
                msg.recordProcessingOutcome(userId, created.id());
                messageRepository.save(msg);
            });
        }

        return created;
    }
}
