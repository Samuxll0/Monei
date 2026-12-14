package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.monei.accounts.Account;
import com.monei.accounts.AccountRepository;
import com.monei.accounts.AccountService;
import com.monei.accounts.AccountType;
import com.monei.categories.Category;
import com.monei.categories.CategoryRepository;
import com.monei.categories.CategoryType;
import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.nlp.MessageParser;
import com.monei.settings.UserSettingsRepository;
import com.monei.stats.StatsService;
import com.monei.users.User;
import com.monei.users.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

class WhatsAppMessageHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-13T18:00:00Z");

    @Test
    void respondeInstruccionesHastaTresVecesPorHoraYNoGuardaNadaSiNumeroNoEstaVinculado() {
        WhatsAppLinkRepository linkRepository = mock(WhatsAppLinkRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        CategoryRepository categoryRepository = mock(CategoryRepository.class);
        UserSettingsRepository userSettingsRepository = mock(UserSettingsRepository.class);
        StatsService statsService = mock(StatsService.class);
        AccountService accountService = mock(AccountService.class);
        WhatsAppTransactionRecorder recorder = mock(WhatsAppTransactionRecorder.class);

        WhatsAppMessageHandler handler = new WhatsAppMessageHandler(
                linkRepository,
                userRepository,
                accountRepository,
                categoryRepository,
                userSettingsRepository,
                new WhatsAppUndoCommandDetector(),
                new WhatsAppQueryCommandDetector(),
                statsService,
                accountService,
                new MessageParser(),
                recorder,
                new ReplyFormatter(),
                new RateLimiter(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        when(linkRepository.findByPhoneE164AndStatus("+573001234567", WhatsAppLinkStatus.LINKED))
                .thenReturn(Optional.empty());

        assertThat(handler.handleIncomingMessage(
                new IncomingMessage("wamid.unlinked.1", "573001234567", "gasté 20000 en almuerzo", NOW)))
                .contains(WhatsAppMessageHandler.REPLY_UNLINKED_INSTRUCTIONS);
        assertThat(handler.handleIncomingMessage(
                new IncomingMessage("wamid.unlinked.2", "573001234567", "saldo", NOW)))
                .contains(WhatsAppMessageHandler.REPLY_UNLINKED_INSTRUCTIONS);
        assertThat(handler.handleIncomingMessage(
                new IncomingMessage("wamid.unlinked.3", "573001234567", "borrar último", NOW)))
                .contains(WhatsAppMessageHandler.REPLY_UNLINKED_INSTRUCTIONS);

        assertThat(handler.handleIncomingMessage(
                new IncomingMessage("wamid.unlinked.4", "573001234567", "resumen", NOW)))
                .isEmpty();

        verify(userRepository, never()).findById(anyLong());
        verify(statsService, never()).getMonthlySummary(anyLong(), any());
        verify(accountService, never()).listAccounts(anyLong(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(recorder, never()).recordTransaction(anyLong(), anyString(), any());
        verify(recorder, never()).undoLastWhatsAppTransaction(anyLong(), anyString(), any());
    }

    @Test
    void traduceFalloDeNegocioSinResponderGuardadoNiCodigoTecnico() {
        WhatsAppLinkRepository linkRepository = mock(WhatsAppLinkRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        CategoryRepository categoryRepository = mock(CategoryRepository.class);
        UserSettingsRepository userSettingsRepository = mock(UserSettingsRepository.class);
        StatsService statsService = mock(StatsService.class);
        AccountService accountService = mock(AccountService.class);
        WhatsAppTransactionRecorder recorder = mock(WhatsAppTransactionRecorder.class);

        WhatsAppLink link = new WhatsAppLink(10L, "hash", NOW.plusSeconds(600), NOW);
        link.markLinked("+573001234567", NOW);
        when(linkRepository.findByPhoneE164AndStatus("+573001234567", WhatsAppLinkStatus.LINKED))
                .thenReturn(Optional.of(link));

        User user = new User("ana@monei.app", "hash", "Ana", NOW);
        user.activate(NOW);
        ReflectionTestUtils.setField(user, "id", 10L);
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));

        Account account = new Account(10L, "Efectivo", AccountType.CASH, Currency.COP, BigDecimal.ZERO, true);
        ReflectionTestUtils.setField(account, "id", 101L);
        when(accountRepository.findAllByUserIdOrdered(10L)).thenReturn(List.of(account));

        Category expenseCat = new Category(
                10L, "Comida", CategoryType.EXPENSE, "#FF5733", "utensils", null, false);
        ReflectionTestUtils.setField(expenseCat, "id", 201L);
        Category otherExpense = new Category(
                10L, "Otros", CategoryType.EXPENSE, "#9E9E9E", "ellipsis", null, true);
        ReflectionTestUtils.setField(otherExpense, "id", 202L);
        when(categoryRepository.findAllByUserIdOrdered(10L)).thenReturn(List.of(expenseCat, otherExpense));

        when(recorder.recordTransaction(anyLong(), anyString(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "ACCOUNT_ARCHIVED", "La cuenta seleccionada está archivada."));

        WhatsAppMessageHandler handler = new WhatsAppMessageHandler(
                linkRepository,
                userRepository,
                accountRepository,
                categoryRepository,
                userSettingsRepository,
                new WhatsAppUndoCommandDetector(),
                new WhatsAppQueryCommandDetector(),
                statsService,
                accountService,
                new MessageParser(),
                recorder,
                new ReplyFormatter(),
                new RateLimiter(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        Optional<String> reply = handler.handleIncomingMessage(
                new IncomingMessage("wamid.fail.1", "573001234567", "gasté 20000 en almuerzo con efectivo", NOW));

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("La cuenta seleccionada está archivada.");
        assertThat(reply.get()).doesNotContain("ACCOUNT_ARCHIVED");
        assertThat(reply.get().toLowerCase()).doesNotContain("guardado");
        assertThat(reply.get().toLowerCase()).doesNotContain("registrado:");
    }

    @Test
    void manejaExcepcionInesperadaSinResponderGuardadoNiExponerDetalles() {
        WhatsAppLinkRepository linkRepository = mock(WhatsAppLinkRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        AccountRepository accountRepository = mock(AccountRepository.class);
        CategoryRepository categoryRepository = mock(CategoryRepository.class);
        UserSettingsRepository userSettingsRepository = mock(UserSettingsRepository.class);
        StatsService statsService = mock(StatsService.class);
        AccountService accountService = mock(AccountService.class);
        WhatsAppTransactionRecorder recorder = mock(WhatsAppTransactionRecorder.class);

        WhatsAppLink link = new WhatsAppLink(10L, "hash", NOW.plusSeconds(600), NOW);
        link.markLinked("+573001234567", NOW);
        when(linkRepository.findByPhoneE164AndStatus("+573001234567", WhatsAppLinkStatus.LINKED))
                .thenReturn(Optional.of(link));

        User user = new User("ana@monei.app", "hash", "Ana", NOW);
        user.activate(NOW);
        ReflectionTestUtils.setField(user, "id", 10L);
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));

        Account account = new Account(10L, "Efectivo", AccountType.CASH, Currency.COP, BigDecimal.ZERO, true);
        ReflectionTestUtils.setField(account, "id", 101L);
        when(accountRepository.findAllByUserIdOrdered(10L)).thenReturn(List.of(account));

        Category expenseCat = new Category(
                10L, "Comida", CategoryType.EXPENSE, "#FF5733", "utensils", null, false);
        ReflectionTestUtils.setField(expenseCat, "id", 201L);
        Category otherExpense = new Category(
                10L, "Otros", CategoryType.EXPENSE, "#9E9E9E", "ellipsis", null, true);
        ReflectionTestUtils.setField(otherExpense, "id", 202L);
        when(categoryRepository.findAllByUserIdOrdered(10L)).thenReturn(List.of(expenseCat, otherExpense));

        when(recorder.recordTransaction(anyLong(), anyString(), any()))
                .thenThrow(new IllegalStateException("SQLException interno"));

        WhatsAppMessageHandler handler = new WhatsAppMessageHandler(
                linkRepository,
                userRepository,
                accountRepository,
                categoryRepository,
                userSettingsRepository,
                new WhatsAppUndoCommandDetector(),
                new WhatsAppQueryCommandDetector(),
                statsService,
                accountService,
                new MessageParser(),
                recorder,
                new ReplyFormatter(),
                new RateLimiter(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        Optional<String> reply = handler.handleIncomingMessage(
                new IncomingMessage("wamid.err.1", "573001234567", "gasté 20000 en almuerzo con efectivo", NOW));

        assertThat(reply).isPresent();
        assertThat(reply.get()).contains("No pudimos registrar tu movimiento");
        assertThat(reply.get()).doesNotContain("SQLException");
        assertThat(reply.get().toLowerCase()).doesNotContain("guardado");
    }
}
