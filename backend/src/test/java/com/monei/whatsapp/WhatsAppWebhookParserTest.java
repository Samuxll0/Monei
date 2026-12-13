package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class WhatsAppWebhookParserTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T18:00:00Z");

    private final WhatsAppWebhookParser parser = new WhatsAppWebhookParser(
            new ObjectMapper(),
            Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

    @Test
    void extraeMensajesDeTextoYNormalizaTelefonosAE164() {
        String payload = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messages": [
                          {
                            "from": "573001234567",
                            "id": "wamid.col.1",
                            "timestamp": "1797184800",
                            "type": "text",
                            "text": { "body": "gasté 20000 en almuerzo" }
                          },
                          {
                            "from": "16505551234",
                            "id": "wamid.us.2",
                            "type": "text",
                            "text": { "body": "recibí 50 dólares" }
                          }
                        ]
                      }
                    }]
                  }]
                }
                """;

        List<IncomingMessage> messages = parser.parseTextMessages(payload.getBytes(StandardCharsets.UTF_8));
        assertThat(messages).hasSize(2);

        IncomingMessage first = messages.get(0);
        assertThat(first.messageId()).isEqualTo("wamid.col.1");
        assertThat(first.from()).isEqualTo("+573001234567");
        assertThat(first.text()).isEqualTo("gasté 20000 en almuerzo");
        assertThat(first.receivedAt()).isEqualTo(Instant.ofEpochSecond(1797184800L));

        IncomingMessage second = messages.get(1);
        assertThat(second.messageId()).isEqualTo("wamid.us.2");
        assertThat(second.from()).isEqualTo("+16505551234");
        assertThat(second.receivedAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    void ignoraEventosDeEstadoMultimediaYMensajesDeGrupo() {
        String payload = """
                {
                  "entry": [{
                    "changes": [{
                      "value": {
                        "statuses": [{ "id": "wamid.status.1", "status": "delivered" }],
                        "messages": [
                          {
                            "from": "573001234567",
                            "id": "wamid.img.1",
                            "type": "image",
                            "image": { "id": "media-1" }
                          },
                          {
                            "from": "573001234567",
                            "id": "wamid.audio.1",
                            "type": "audio",
                            "audio": { "id": "media-2" }
                          },
                          {
                            "from": "573001234567",
                            "id": "wamid.grp.1",
                            "group_id": "120363000000@g.us",
                            "type": "text",
                            "text": { "body": "gasto grupal" }
                          }
                        ]
                      }
                    }]
                  }]
                }
                """;

        assertThat(parser.parseTextMessages(payload.getBytes(StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    void toleraJsonMalFormadoOVacioSinLanzarExcepcion() {
        assertThat(parser.parseTextMessages(null)).isEmpty();
        assertThat(parser.parseTextMessages(new byte[0])).isEmpty();
        assertThat(parser.parseTextMessages("{json roto".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(parser.parseTextMessages("[]".getBytes(StandardCharsets.UTF_8))).isEmpty();
    }
}
