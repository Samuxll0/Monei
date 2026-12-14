package com.monei.whatsapp;

import com.monei.accounts.AccountRepository;
import com.monei.accounts.AccountService;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.categories.CategoryRepository;
import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.nlp.AccountCandidate;
import com.monei.nlp.CategoryCandidate;
import com.monei.nlp.MessageParser;
import com.monei.nlp.ParseResult;
import com.monei.nlp.ParserUserContext;
import com.monei.nlp.TextNormalizer;
import com.monei.settings.UserSettings;
import com.monei.settings.UserSettingsRepository;
import com.monei.stats.StatsService;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.transactions.TransactionType;
import com.monei.transactions.dto.TransactionResponse;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Conecta mensajes entrantes de números vinculados con {@link MessageParser},
 * {@link WhatsAppTransactionRecorder} y {@link ReplyFormatter} bajo el contexto del usuario dueño del vínculo.
 */
@Service
public class WhatsAppMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppMessageHandler.class);
    public static final String REPLY_UNLINKED_INSTRUCTIONS =
            "Para usar Monei por WhatsApp, vincula tu número desde la app en Configuración → WhatsApp.";
    private static final String UNLINKED_RATE_LIMIT_PREFIX = "whatsapp-unlinked:";
    private static final int UNLINKED_MAX_REPLIES_PER_HOUR = 3;
    private static final Duration UNLINKED_RATE_LIMIT_WINDOW = Duration.ofHours(1);
    private static final Duration UNDO_WINDOW = Duration.ofHours(24);
    private static final String REPLY_INACTIVE_USER =
            "Tu cuenta debe estar verificada y activa en Monei para registrar movimientos por WhatsApp.";
    private static final String REPLY_TRANSFER_NOT_SUPPORTED =
            "Por ahora no es posible registrar transferencias por WhatsApp. Regístrala desde la app de Monei.";
    private static final String REPLY_UNEXPECTED_ERROR =
            "No pudimos registrar tu movimiento en este momento. Intenta de nuevo en unos minutos.";
    private static final String REPLY_NO_RECENT_WHATSAPP_TRANSACTIONS =
            "No tienes movimientos recientes por WhatsApp para borrar.";
    private static final String REPLY_UNDO_UNEXPECTED_ERROR =
            "No pudimos borrar tu último movimiento en este momento. Intenta de nuevo en unos minutos.";
    private static final String REPLY_QUERY_UNEXPECTED_ERROR =
            "No pudimos consultar tu información en este momento. Intenta de nuevo en unos minutos.";

    private final WhatsAppLinkRepository linkRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final WhatsAppUndoCommandDetector undoCommandDetector;
    private final WhatsAppQueryCommandDetector queryCommandDetector;
    private final StatsService statsService;
    private final AccountService accountService;
    private final MessageParser messageParser;
    private final WhatsAppTransactionRecorder transactionRecorder;
    private final ReplyFormatter replyFormatter;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public WhatsAppMessageHandler(
            WhatsAppLinkRepository linkRepository,
            UserRepository userRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            UserSettingsRepository userSettingsRepository,
            WhatsAppUndoCommandDetector undoCommandDetector,
            WhatsAppQueryCommandDetector queryCommandDetector,
            StatsService statsService,
            AccountService accountService,
            MessageParser messageParser,
            WhatsAppTransactionRecorder transactionRecorder,
            ReplyFormatter replyFormatter,
            RateLimiter rateLimiter,
            Clock clock) {
        this.linkRepository = linkRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.userSettingsRepository = userSettingsRepository;
        this.undoCommandDetector = undoCommandDetector;
        this.queryCommandDetector = queryCommandDetector;
        this.statsService = statsService;
        this.accountService = accountService;
        this.messageParser = messageParser;
        this.transactionRecorder = transactionRecorder;
        this.replyFormatter = replyFormatter;
        this.rateLimiter = rateLimiter;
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
            return handleUnlinkedPhone(normalizedPhone);
        }

        Long userId = activeLink.get().getUserId();
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return Optional.of(REPLY_INACTIVE_USER);
        }

        if (undoCommandDetector.isUndoCommand(message.text())) {
            return handleUndoCommand(userId, message.messageId());
        }

        Optional<WhatsAppQueryCommandDetector.QueryCommand> queryCommand =
                queryCommandDetector.detect(message.text());
        if (queryCommand.isPresent()) {
            return handleQueryCommand(userId, message.messageId(), queryCommand.get());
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
            Optional<UserSettings> settings = userSettingsRepository.findByUserId(userId);
            Currency displayCurrency = settings
                    .map(UserSettings::getMainCurrency)
                    .orElse(created.currency());
            String dateFormat = settings
                    .map(UserSettings::getDateFormat)
                    .orElse(UserSettings.DEFAULT_DATE_FORMAT);
            return Optional.of(replyFormatter.formatConfirmation(
                    created, parsed.warnings(), displayCurrency, dateFormat));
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

    private Optional<String> handleUnlinkedPhone(String normalizedPhone) {
        if (!rateLimiter.tryConsume(
                UNLINKED_RATE_LIMIT_PREFIX + normalizedPhone,
                UNLINKED_MAX_REPLIES_PER_HOUR,
                UNLINKED_RATE_LIMIT_WINDOW)) {
            log.warn(
                    "Límite de respuestas a número no vinculado excedido phone={}",
                    PhoneNumberNormalizer.mask(normalizedPhone));
            return Optional.empty();
        }
        log.info(
                "Instrucciones enviadas a número no vinculado phone={}",
                PhoneNumberNormalizer.mask(normalizedPhone));
        return Optional.of(REPLY_UNLINKED_INSTRUCTIONS);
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

    private Optional<String> handleUndoCommand(Long userId, String messageId) {
        try {
            Instant cutoff = clock.instant().minus(UNDO_WINDOW);
            Optional<TransactionResponse> deleted = transactionRecorder
                    .undoLastWhatsAppTransaction(userId, messageId, cutoff);
            if (deleted.isEmpty()) {
                log.info(
                        "Sin movimientos recientes por WhatsApp para deshacer userId={} messageId={}",
                        userId,
                        messageId);
                return Optional.of(REPLY_NO_RECENT_WHATSAPP_TRANSACTIONS);
            }

            TransactionResponse deletedTx = deleted.get();
            Optional<UserSettings> settings = userSettingsRepository.findByUserId(userId);
            Currency displayCurrency = settings
                    .map(UserSettings::getMainCurrency)
                    .orElse(deletedTx.currency());
            String dateFormat = settings
                    .map(UserSettings::getDateFormat)
                    .orElse(UserSettings.DEFAULT_DATE_FORMAT);

            log.info(
                    "Movimiento de WhatsApp deshecho userId={} messageId={} transactionId={}",
                    userId,
                    messageId,
                    deletedTx.id());
            return Optional.of(replyFormatter.formatUndoConfirmation(
                    deletedTx, displayCurrency, dateFormat));
        } catch (ApiException ex) {
            log.warn(
                    "Error de negocio al deshacer movimiento de WhatsApp userId={} messageId={} code={}",
                    userId,
                    messageId,
                    ex.getCode());
            return Optional.of(REPLY_UNDO_UNEXPECTED_ERROR);
        } catch (RuntimeException ex) {
            log.error(
                    "Error inesperado al deshacer movimiento de WhatsApp userId={} messageId={} error={}",
                    userId,
                    messageId,
                    ex.getClass().getSimpleName());
            return Optional.of(REPLY_UNDO_UNEXPECTED_ERROR);
        }
    }

    private Optional<String> handleQueryCommand(
            Long userId,
            String messageId,
            WhatsAppQueryCommandDetector.QueryCommand queryCommand) {
        try {
            Optional<UserSettings> settings = userSettingsRepository.findByUserId(userId);
            Currency displayCurrency = settings
                    .map(UserSettings::getMainCurrency)
                    .orElse(Currency.COP);

            String reply = switch (queryCommand) {
                case WhatsAppQueryCommandDetector.QueryCommand.MonthlySummary ignored -> {
                    MonthlySummaryResponse summary = statsService.getMonthlySummary(userId, null);
                    transactionRecorder.recordNonTransactionalMessage(userId, messageId);
                    log.info(
                            "Consulta mensual respondida por WhatsApp userId={} messageId={} type=MONTHLY_SUMMARY",
                            userId,
                            messageId);
                    yield replyFormatter.formatMonthlySummary(summary, displayCurrency);
                }
                case WhatsAppQueryCommandDetector.QueryCommand.AllBalances ignored -> {
                    AccountsListResponse accountsList = accountService.listAccounts(userId, false);
                    transactionRecorder.recordNonTransactionalMessage(userId, messageId);
                    log.info(
                            "Consulta de saldos respondida por WhatsApp userId={} messageId={} type=ALL_BALANCES",
                            userId,
                            messageId);
                    yield replyFormatter.formatAllBalances(accountsList, displayCurrency);
                }
                case WhatsAppQueryCommandDetector.QueryCommand.AccountBalance accountQuery -> {
                    AccountsListResponse accountsList = accountService.listAccounts(userId, false);
                    transactionRecorder.recordNonTransactionalMessage(userId, messageId);
                    log.info(
                            "Consulta de cuenta respondida por WhatsApp userId={} messageId={} type=ACCOUNT_BALANCE",
                            userId,
                            messageId);
                    yield resolveAccountQueryReply(accountQuery.accountQuery(), accountsList, displayCurrency);
                }
            };
            return Optional.of(reply);
        } catch (ApiException ex) {
            log.warn(
                    "Error de negocio al consultar por WhatsApp userId={} messageId={} code={}",
                    userId,
                    messageId,
                    ex.getCode());
            return Optional.of(REPLY_QUERY_UNEXPECTED_ERROR);
        } catch (RuntimeException ex) {
            log.error(
                    "Error inesperado al consultar por WhatsApp userId={} messageId={} error={}",
                    userId,
                    messageId,
                    ex.getClass().getSimpleName());
            return Optional.of(REPLY_QUERY_UNEXPECTED_ERROR);
        }
    }

    private String resolveAccountQueryReply(
            String rawAccountQuery,
            AccountsListResponse accountsList,
            Currency displayCurrency) {
        List<AccountWithBalanceResponse> activeAccounts = accountsList.accounts();
        if (activeAccounts == null || activeAccounts.isEmpty()) {
            return replyFormatter.formatNoActiveAccountsMessage();
        }
        String normalizedQuery = TextNormalizer.normalize(rawAccountQuery);
        List<AccountWithBalanceResponse> exactMatches = activeAccounts.stream()
                .filter(acc -> TextNormalizer.normalize(acc.name()).equals(normalizedQuery))
                .toList();
        if (exactMatches.size() == 1) {
            return replyFormatter.formatSingleAccountBalance(exactMatches.getFirst(), displayCurrency);
        }
        if (exactMatches.size() > 1) {
            return replyFormatter.formatMatchingAccountBalances(exactMatches, displayCurrency);
        }

        List<AccountWithBalanceResponse> partialMatches = activeAccounts.stream()
                .filter(acc -> TextNormalizer.normalize(acc.name()).contains(normalizedQuery))
                .toList();
        if (partialMatches.size() == 1) {
            return replyFormatter.formatSingleAccountBalance(partialMatches.getFirst(), displayCurrency);
        }
        if (partialMatches.size() > 1) {
            return replyFormatter.formatMatchingAccountBalances(partialMatches, displayCurrency);
        }
        return replyFormatter.formatAccountNotFound(rawAccountQuery, activeAccounts);
    }
}
