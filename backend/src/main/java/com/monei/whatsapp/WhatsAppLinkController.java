package com.monei.whatsapp;

import com.monei.auth.CurrentUserProvider;
import com.monei.whatsapp.dto.WhatsAppLinkCodeResponse;
import com.monei.whatsapp.dto.WhatsAppLinkStatusResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints autenticados para generar códigos de vinculación de WhatsApp, consultar el estado
 * y desvincular el número sin afectar transacciones existentes.
 */
@RestController
@RequestMapping("/api/v1/whatsapp")
public class WhatsAppLinkController {

    private final CurrentUserProvider currentUserProvider;
    private final WhatsAppLinkService linkService;

    public WhatsAppLinkController(
            CurrentUserProvider currentUserProvider,
            WhatsAppLinkService linkService) {
        this.currentUserProvider = currentUserProvider;
        this.linkService = linkService;
    }

    @PostMapping("/link-code")
    public ResponseEntity<WhatsAppLinkCodeResponse> generateLinkCode() {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(linkService.generateCode(userId));
    }

    @GetMapping("/link")
    public ResponseEntity<WhatsAppLinkStatusResponse> getLinkStatus() {
        Long userId = currentUserProvider.requireUserId();
        return ResponseEntity.ok(linkService.getStatus(userId));
    }

    @DeleteMapping("/link")
    public ResponseEntity<Void> unlink() {
        Long userId = currentUserProvider.requireUserId();
        linkService.unlink(userId);
        return ResponseEntity.noContent().build();
    }
}
