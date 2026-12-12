package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

class MetaWhatsAppClientTest {

    private static final String TEST_SECRET_TOKEN = "super-secret-token-test";
    private static final String TEST_PHONE_NUMBER_ID = "10987654321";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;
    private final Queue<StubResponse> queuedResponses = new ConcurrentLinkedQueue<>();
    private final List<CapturedRequest> capturedRequests = new CopyOnWriteArrayList<>();
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() throws IOException {
        queuedResponses.clear();
        capturedRequests.clear();

        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            byte[] requestBytes = exchange.getRequestBody().readAllBytes();
            String body = new String(requestBytes, StandardCharsets.UTF_8);
            capturedRequests.add(new CapturedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    body));

            StubResponse stub = queuedResponses.poll();
            if (stub == null) {
                stub = new StubResponse(500, "{\"error\":{\"code\":500}}");
            }
            byte[] responseBytes = stub.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(stub.status(), responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        server.start();

        Logger clientLogger = (Logger) LoggerFactory.getLogger(MetaWhatsAppClient.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        clientLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        Logger clientLogger = (Logger) LoggerFactory.getLogger(MetaWhatsAppClient.class);
        if (logAppender != null) {
            clientLogger.detachAppender(logAppender);
            logAppender.stop();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void enviaMensajeDeTextoExitosoConContratoOficialDeMeta() throws Exception {
        queuedResponses.add(new StubResponse(
                200,
                """
                {"messaging_product":"whatsapp","contacts":[{"input":"+573001234567","wa_id":"573001234567"}],"messages":[{"id":"wamid.HBgMNTczMDAxMjM0NTY3"}]}
                """));
        List<Long> recordedDelays = new ArrayList<>();
        MetaWhatsAppClient client = new MetaWhatsAppClient(
                buildProperties(), objectMapper, recordedDelays::add);

        WhatsAppSendResult result = client.sendText("300 123-4567", "Confirmación de gasto $20.000");

        assertThat(result.sent()).isTrue();
        assertThat(result.recipientE164()).isEqualTo("+573001234567");
        assertThat(result.providerMessageId()).isEqualTo("wamid.HBgMNTczMDAxMjM0NTY3");
        assertThat(recordedDelays).isEmpty();

        assertThat(capturedRequests).hasSize(1);
        CapturedRequest captured = capturedRequests.getFirst();
        assertThat(captured.method()).isEqualTo("POST");
        assertThat(captured.path()).isEqualTo("/v23.0/" + TEST_PHONE_NUMBER_ID + "/messages");
        assertThat(captured.authorizationHeader()).isEqualTo("Bearer " + TEST_SECRET_TOKEN);

        JsonNode json = objectMapper.readTree(captured.body());
        assertThat(json.path("messaging_product").asText()).isEqualTo("whatsapp");
        assertThat(json.path("recipient_type").asText()).isEqualTo("individual");
        assertThat(json.path("to").asText()).isEqualTo("+573001234567");
        assertThat(json.path("type").asText()).isEqualTo("text");
        assertThat(json.path("text").path("preview_url").asBoolean()).isFalse();
        assertThat(json.path("text").path("body").asText())
                .isEqualTo("Confirmación de gasto $20.000");
    }

    @Test
    void reintentaConEsperaCrecienteAnte429Y503HastaTercerIntento() {
        queuedResponses.add(new StubResponse(503, "{\"error\":{\"code\":2,\"message\":\"Temporarily unavailable\"}}"));
        queuedResponses.add(new StubResponse(429, "{\"error\":{\"code\":130429,\"message\":\"Rate limit hit\"}}"));
        queuedResponses.add(new StubResponse(200, "{\"messages\":[{\"id\":\"wamid.retry.ok\"}]}"));

        List<Long> recordedDelays = new ArrayList<>();
        MetaWhatsAppClient client = new MetaWhatsAppClient(
                buildProperties(), objectMapper, recordedDelays::add);

        String secretMessageBody = "Texto confidencial del usuario 998877";
        WhatsAppSendResult result = client.sendText("+573001234567", secretMessageBody);

        assertThat(result.sent()).isTrue();
        assertThat(result.providerMessageId()).isEqualTo("wamid.retry.ok");
        assertThat(capturedRequests).hasSize(3);
        assertThat(recordedDelays).containsExactly(10L, 20L);
        assertLogsContainNoSecretsOrPii(secretMessageBody);
    }

    @Test
    void agotaTresIntentosAnteError500PersistenteSinTumbarLaAplicacion() {
        queuedResponses.add(new StubResponse(500, "{\"error\":{\"code\":1}}"));
        queuedResponses.add(new StubResponse(500, "{\"error\":{\"code\":1}}"));
        queuedResponses.add(new StubResponse(500, "{\"error\":{\"code\":1}}"));

        List<Long> recordedDelays = new ArrayList<>();
        MetaWhatsAppClient client = new MetaWhatsAppClient(
                buildProperties(), objectMapper, recordedDelays::add);

        String secretMessageBody = "Saldo privado 555000";
        WhatsAppSendResult result = client.sendText("+573001234567", secretMessageBody);

        assertThat(result.sent()).isFalse();
        assertThat(result.retryableError()).isTrue();
        assertThat(result.httpStatus()).isEqualTo(500);
        assertThat(capturedRequests).hasSize(3);
        assertThat(recordedDelays).containsExactly(10L, 20L);
        assertLogsContainNoSecretsOrPii(secretMessageBody);
    }

    @ParameterizedTest(name = "error permanente HTTP {0} / código {1} no reintenta")
    @CsvSource({
        "400, 131030, Recipient phone number not in allowed list",
        "400, 131047, Re-engagement message window closed",
        "401, 190, Invalid OAuth access token"
    })
    void noReintentaErroresPermanentesDeMetaYNoFiltraSecretosEnLogs(
            int httpStatus, int metaErrorCode, String providerMessage) {
        queuedResponses.add(new StubResponse(
                httpStatus,
                "{\"error\":{\"code\":" + metaErrorCode + ",\"message\":\"" + providerMessage + "\"}}"));

        List<Long> recordedDelays = new ArrayList<>();
        MetaWhatsAppClient client = new MetaWhatsAppClient(
                buildProperties(), objectMapper, recordedDelays::add);

        String secretMessageBody = "Nota confidencial ABC123";
        WhatsAppSendResult result = client.sendText("+573001234567", secretMessageBody);

        assertThat(result.sent()).isFalse();
        assertThat(result.retryableError()).isFalse();
        assertThat(result.httpStatus()).isEqualTo(httpStatus);
        assertThat(result.providerErrorCode()).isEqualTo(metaErrorCode);
        assertThat(capturedRequests).hasSize(1);
        assertThat(recordedDelays).isEmpty();
        assertLogsContainNoSecretsOrPii(secretMessageBody);
    }

    @Test
    void exigeVariablesDeEntornoCuandoSeInstanciaClienteMeta() {
        WhatsAppProperties missingToken = buildProperties();
        missingToken.setAccessToken("");
        assertThatThrownBy(() -> new MetaWhatsAppClient(missingToken, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WHATSAPP_ACCESS_TOKEN");

        WhatsAppProperties missingPhoneId = buildProperties();
        missingPhoneId.setPhoneNumberId(" ");
        assertThatThrownBy(() -> new MetaWhatsAppClient(missingPhoneId, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WHATSAPP_PHONE_NUMBER_ID");
    }

    private WhatsAppProperties buildProperties() {
        WhatsAppProperties properties = new WhatsAppProperties();
        properties.setProvider("meta");
        properties.setBaseUrl("http://localhost:" + server.getAddress().getPort());
        properties.setApiVersion("v23.0");
        properties.setAccessToken(TEST_SECRET_TOKEN);
        properties.setPhoneNumberId(TEST_PHONE_NUMBER_ID);
        properties.setConnectTimeoutMs(2000);
        properties.setReadTimeoutMs(2000);
        properties.setRetryDelaysMs(List.of(10L, 20L));
        return properties;
    }

    private void assertLogsContainNoSecretsOrPii(String secretMessageBody) {
        List<String> loggedMessages = logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
        assertThat(loggedMessages).isNotEmpty();
        assertThat(loggedMessages).allSatisfy(msg -> {
            assertThat(msg).doesNotContain(TEST_SECRET_TOKEN);
            assertThat(msg).doesNotContain("Bearer");
            assertThat(msg).doesNotContain("3001234567");
            assertThat(msg).doesNotContain(secretMessageBody);
        });
    }

    private record StubResponse(int status, String body) {}

    private record CapturedRequest(
            String method, String path, String authorizationHeader, String body) {}
}
