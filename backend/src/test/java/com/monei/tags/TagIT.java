package com.monei.tags;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.common.error.ApiException;
import com.monei.tags.dto.TagResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

class TagIT extends AbstractTwoUserIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TagService tagService;

    @Autowired
    private TagRepository tagRepository;

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void createsNormalizedTagsReusesExistingOnesAndIgnoresDuplicatesWithinSameTransaction() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = insertAccount(userA.userId(), "Efectivo");
        Long tx1Id = insertTransaction(userA.userId(), accountId, "35000.00");
        Long tx2Id = insertTransaction(userA.userId(), accountId, "48000.00");

        List<TagResponse> firstAttached = tagService.attachTagsToTransaction(
                userA.userId(),
                tx1Id,
                List.of("  #Viaje  ", "Cumpleaños", "viaje", "VIAJE"));
        assertThat(firstAttached)
                .extracting(TagResponse::name)
                .containsExactly("viaje", "cumpleaños");

        Long viajeTagId = firstAttached.get(0).id();
        Long cumpleTagId = firstAttached.get(1).id();

        List<TagResponse> secondAttached = tagService.attachTagsToTransaction(
                userA.userId(),
                tx2Id,
                List.of("VÍAJE", "cumpleanos", "trabajo"));
        assertThat(secondAttached)
                .extracting(TagResponse::id)
                .containsSubsequence(viajeTagId, cumpleTagId);
        assertThat(secondAttached)
                .extracting(TagResponse::name)
                .containsExactly("viaje", "cumpleaños", "trabajo");

        assertThat(tagRepository.findAllByUserIdOrderByNameAsc(userA.userId())).hasSize(3);
        assertThat(tagService.getTagsForTransaction(userA.userId(), tx2Id))
                .extracting(TagResponse::name)
                .containsExactlyInAnyOrder("viaje", "cumpleaños", "trabajo");
    }

    @Test
    void enforcesMaxTenTagsAndValidTagLength() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = insertAccount(userA.userId(), "Banco");
        Long txId = insertTransaction(userA.userId(), accountId, "12000.00");

        List<String> tenTags = List.of(
                "uno", "dos", "tres", "cuatro", "cinco",
                "seis", "siete", "ocho", "nueve", "diez");
        List<TagResponse> attached = tagService.attachTagsToTransaction(userA.userId(), txId, tenTags);
        assertThat(attached).hasSize(10);

        List<String> elevenTags = List.of(
                "uno", "dos", "tres", "cuatro", "cinco",
                "seis", "siete", "ocho", "nueve", "diez", "once");
        assertThatThrownBy(() -> tagService.attachTagsToTransaction(userA.userId(), txId, elevenTags))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThatThrownBy(() -> tagService.attachTagsToTransaction(userA.userId(), txId, List.of("  #  ")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThatThrownBy(() -> tagService.attachTagsToTransaction(
                        userA.userId(), txId, List.of("a".repeat(31))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void cascadesTransactionDeletionToRelationsWhilePreservingTags() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = insertAccount(userA.userId(), "Efectivo");
        Long txId = insertTransaction(userA.userId(), accountId, "90000.00");

        tagService.attachTagsToTransaction(userA.userId(), txId, List.of("vacaciones", "hotel"));

        Integer relationsBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_tags WHERE transaction_id = ?",
                Integer.class,
                txId);
        assertThat(relationsBefore).isEqualTo(2);

        jdbcTemplate.update("DELETE FROM transactions WHERE id = ?", txId);

        Integer relationsAfter = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_tags WHERE transaction_id = ?",
                Integer.class,
                txId);
        assertThat(relationsAfter).isZero();
        assertThat(tagRepository.findAllByUserIdOrderByNameAsc(userA.userId()))
                .extracting(Tag::getName)
                .containsExactly("hotel", "vacaciones");
    }

    @Test
    void autocompletesTagsIsolatesBetweenUsersAndRequiresAuthentication() {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        Long accountA = insertAccount(userA.userId(), "Efectivo A");
        Long txA = insertTransaction(userA.userId(), accountA, "20000.00");
        tagService.attachTagsToTransaction(userA.userId(), txA, List.of("Viaje", "Cumpleaños", "Mercado"));

        ResponseEntity<TagResponse[]> allA = restTemplate.exchange(
                "/api/v1/tags",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                TagResponse[].class);
        assertThat(allA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(allA.getBody()))
                .extracting(TagResponse::name)
                .containsExactly("cumpleaños", "mercado", "viaje");

        ResponseEntity<TagResponse[]> queryCumple = restTemplate.exchange(
                "/api/v1/tags?q=cumpleanos",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                TagResponse[].class);
        assertThat(queryCumple.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(queryCumple.getBody()))
                .extracting(TagResponse::name)
                .containsExactly("cumpleaños");

        ResponseEntity<TagResponse[]> queryHash = restTemplate.exchange(
                URI.create("http://localhost:" + port + "/api/v1/tags?q=%23vi"),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                TagResponse[].class);
        assertThat(queryHash.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(queryHash.getBody()))
                .extracting(TagResponse::name)
                .containsExactly("viaje");

        ResponseEntity<TagResponse[]> listOfB = restTemplate.exchange(
                "/api/v1/tags",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB)),
                TagResponse[].class);
        assertThat(listOfB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listOfB.getBody()).isEmpty();

        Long accountB = insertAccount(userB.userId(), "Efectivo B");
        Long txB = insertTransaction(userB.userId(), accountB, "15000.00");
        tagService.attachTagsToTransaction(userB.userId(), txB, List.of("viaje"));

        assertThat(tagService.getTagsForTransaction(userB.userId(), txB))
                .extracting(TagResponse::name)
                .containsExactly("viaje");

        assertThatThrownBy(() -> tagService.attachTagsToTransaction(userB.userId(), txA, List.of("intrusa")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<String> unauthenticated = restTemplate.getForEntity("/api/v1/tags", String.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private Long insertAccount(Long userId, String name) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var ps = connection.prepareStatement(
                    "INSERT INTO accounts (user_id, name, type) VALUES (?, ?, 'CASH')",
                    new String[] {"id"});
            ps.setLong(1, userId);
            ps.setString(2, name);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private Long insertTransaction(Long userId, Long accountId, String amount) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var ps = connection.prepareStatement(
                    "INSERT INTO transactions (user_id, account_id, amount, occurred_on) VALUES (?, ?, ?, ?)",
                    new String[] {"id"});
            ps.setLong(1, userId);
            ps.setLong(2, accountId);
            ps.setBigDecimal(3, new BigDecimal(amount));
            ps.setObject(4, LocalDate.of(2026, 12, 1));
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }
}
