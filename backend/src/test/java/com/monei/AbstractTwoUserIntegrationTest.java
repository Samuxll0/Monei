package com.monei;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.users.User;
import com.monei.users.UserRepository;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Plantilla reutilizable para pruebas de integración con dos usuarios (Usuario A y Usuario B).
 *
 * <p>Cómo reutilizarla en futuras épicas (RNF-SEG-04):
 * <ol>
 *   <li>Heredar de esta clase en el {@code *IT} del módulo (por ejemplo {@code AccountAccessIT}).</li>
 *   <li>En {@code @BeforeEach}, llamar a {@link #cleanUsersAndAuthTables()} (después de limpiar las
 *       tablas hijas del módulo si aún no usan borrado en cascada).</li>
 *   <li>Crear dos sesiones independientes con {@link #createAuthenticatedUser(String, String, String)}
 *       ({@code userA} y {@code userB}).</li>
 *   <li>Enviar las peticiones de A y B con {@link #bearerHeaders(TestUserSession)} y verificar que B
 *       siempre recibe {@code 404} al intentar leer, editar o eliminar recursos de A sin alterar datos.</li>
 * </ol>
 */
public abstract class AbstractTwoUserIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    protected TestRestTemplate restTemplate;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected record TestUserSession(Long userId, String email, String accessToken) {
    }

    protected void cleanUsersAndAuthTables() {
        jdbcTemplate.execute("DELETE FROM whatsapp_links");
        jdbcTemplate.execute("DELETE FROM whatsapp_messages");
        jdbcTemplate.execute("DELETE FROM transaction_tags");
        jdbcTemplate.execute("DELETE FROM transactions");
        jdbcTemplate.execute("DELETE FROM tags");
        jdbcTemplate.execute("DELETE FROM accounts");
        jdbcTemplate.execute("DELETE FROM categories");
        jdbcTemplate.execute("DELETE FROM user_settings");
        jdbcTemplate.execute("DELETE FROM password_reset_tokens");
        jdbcTemplate.execute("DELETE FROM refresh_tokens");
        jdbcTemplate.execute("DELETE FROM email_verification_tokens");
        jdbcTemplate.execute("DELETE FROM users");
    }

    protected TestUserSession createAuthenticatedUser(String name, String email, String rawPassword) {
        Instant now = Instant.now();
        User user = new User(email, passwordEncoder.encode(rawPassword), name, now);
        user.activate(now);
        User savedUser = userRepository.save(user);

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest(email, rawPassword),
                AccessTokenResponse.class);

        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResponse.getBody()).isNotNull();
        return new TestUserSession(savedUser.getId(), savedUser.getEmail(), loginResponse.getBody().accessToken());
    }

    protected HttpHeaders bearerHeaders(TestUserSession session) {
        return bearerHeaders(session.accessToken());
    }

    protected HttpHeaders bearerHeaders(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return headers;
    }
}
