package com.monei.whatsapp;

import com.monei.accounts.AccountRepository;
import com.monei.categories.CategoryRepository;
import com.monei.common.error.ApiException;
import com.monei.nlp.AccountCandidate;
import com.monei.nlp.CategoryCandidate;
import com.monei.nlp.MessageParser;
import com.monei.nlp.ParseResult;
import com.monei.nlp.ParserUserContext;
import com.monei.transactions.TransactionType;
import com.monei.transactions.dto.TransactionResponse;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Conecta mensajes entrantes de números vinculados con {@link MessageParser} y
 * {@link WhatsAppTransactionRecorder} bajo el contexto del usuario dueño del vínculo.
 */
@Service
public class WhatsAppMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppMessageHandler.class);
    private static final DateTimeFormatter CONFIRMATION_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String REPLY_INACTIVE_USER =
            "Tu cuenta debe estar verificada y activa en Monei para registrar movimientos por WhatsApp.";
    private static final String REPLY_TRANSFER_NOT_SUPPORTED =
            "Por ahora no es posible registrar transferencias por WhatsApp. Regístrala desde la app de Monei.";
    private static final String REPLY_UNEXPECTED_ERROR =
            "No pudimos registrar tu movimiento en este momento. Intenta de nuevo en unos minutos.";

    private final WhatsAppLinkRepository linkRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final MessageParser messageParser;
    private final WhatsAppTransactionRecorder transactionRecorder;
    private final Clock clock;

    public WhatsAppMessageHandler(
            WhatsAppLinkRepository linkRepository,
            UserRepository userRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            MessageParser messageParser,
            WhatsAppTransactionRecorder transactionRecorder,
            Clock clock) {
        this.linkRepository = linkRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.messageParser = messageParser;
        this.transactionRecorder = transactionRecorder;
        this.clock = clock;
    }

    public Optional<String> handleIncomingMessage(IncomingMessage message) {
        if (message == null || message.text() == null) {
            return Optional.empty();
        }

        final String normalizedPhone;
        try {
            normalizedPhone = PhoneNumberNormalizer.normalizeToE164(message.from());
        } catch (IllegalArgumentException ex) {
            log.warn("No se pudo normalizar el número remitente de WhatsApp en el handler de movimientos");
            return Optional.empty();
        }

        Optional<WhatsAppLink> activeLink = linkRepository.findByPhoneE164AndStatus(
                normalizedPhone, WhatsAppLinkStatus.LINKED);
        if (activeLink.isEmpty()) {
            return Optional.empty();
        }

        Long userId = activeLink.get().getUserId();
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return Optional.of(REPLY_INACTIVE_USER);
        }

        List<AccountCandidate> accounts = accountRepository.findAllByUserIdOrdered(userId).stream()
                .map(AccountCandidate::from)
                .toList();
        List<CategoryCandidate> categories = categoryRepository.findAllByUserIdOrdered(userId).stream()
                .map(CategoryCandidate::from)
                .toList();
        ParserUserContext userContext = new ParserUserContext(accounts, categories);

        ParseResult parseResult = messageParser.parse(message.text(), userContext, clock);
        if (parseResult instanceof ParseResult.NotUnderstood notUnderstood) {
            return Optional.of(formatHelpReply(notUnderstood));
        }

        ParseResult.Parsed parsed = (ParseResult.Parsed) parseResult;
        if (parsed.transaction().type() == TransactionType.TRANSFER) {
            return Optional.of(REPLY_TRANSFER_NOT_SUPPORTED);
        }

        try {
            TransactionResponse created = transactionRecorder.recordTransaction(
                    userId,
                    message.messageId(),
                    parsed.transaction());
            log.info(
                    "Movimiento registrado por WhatsApp userId={} messageId={} transactionId={}",
                    userId,
                    message.messageId(),
                    created.id());
            return Optional.of(formatBasicConfirmation(created));
        } catch (ApiException ex) {
            log.warn(
                    "Regla de negocio impidió registrar movimiento por WhatsApp userId={} messageId={} code={}",
                    userId,
                    message.messageId(),
                    ex.getCode());
            return Optional.of(translateBusinessError(ex));
        } catch (RuntimeException ex) {
            log.error(
                    "Error inesperado al registrar movimiento por WhatsApp userId={} messageId={} error={}",
                    userId,
                    message.messageId(),
                    ex.getClass().getSimpleName());
            return Optional.of(REPLY_UNEXPECTED_ERROR);
        }
    }

    private static String formatHelpReply(ParseResult.NotUnderstood notUnderstood) {
        if (notUnderstood.examples().isEmpty()) {
            return notUnderstood.message();
        }
        return notUnderstood.message() + " Ejemplos: " + String.join(" | ", notUnderstood.examples());
    }

    private static String translateBusinessError(ApiException ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return "No fue posible registrar el movimiento por una regla de tu cuenta o categoría. Verifica e intenta de nuevo.";
        }
        return "No fue posible registrar el movimiento: " + message;
    }

    private static String formatBasicConfirmation(TransactionResponse tx) {
        String typeLabel = tx.type() == TransactionType.INCOME ? "Ingreso" : "Gasto";
        String amountText = formatPlainAmount(tx.amount()) + " " + tx.currency();
        String categoryLabel = tx.categoryName() != null ? tx.categoryName() : "Sin categoría";
        String accountLabel = tx.accountName() != null ? tx.accountName() : "Cuenta principal";
        String dateLabel = CONFIRMATION_DATE_FORMAT.format(tx.occurredOn());
        return "Movimiento registrado: " + typeLabel + " de " + amountText
                + " en " + categoryLabel + " (" + accountLabel + ", " + dateLabel + ").";
    }

    private static String formatPlainAmount(BigDecimal amount) {
        if (amount == null) {
            return "0";
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        if (normalized.scale() <= 0) {
            return normalized.setScale(0).toPlainString();
        }
        return amount.toPlainString();
    }
}
