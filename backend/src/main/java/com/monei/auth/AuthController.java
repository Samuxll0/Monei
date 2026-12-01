package com.monei.auth;

import com.monei.auth.AuthService.AuthSessionResult;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.ForgotPasswordRequest;
import com.monei.auth.dto.LoginRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.RegisterRequest;
import com.monei.auth.dto.RegisterResponse;
import com.monei.auth.dto.ResendVerificationRequest;
import com.monei.auth.dto.ResetPasswordRequest;
import com.monei.auth.dto.VerifyEmailRequest;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints públicos de autenticación: registro, verificación, inicio y renovación de sesión.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final RegistrationService registrationService;
    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final RefreshCookieHelper refreshCookieHelper;

    public AuthController(
            RegistrationService registrationService,
            AuthService authService,
            PasswordResetService passwordResetService,
            RefreshCookieHelper refreshCookieHelper) {
        this.registrationService = registrationService;
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.refreshCookieHelper = refreshCookieHelper;
    }

    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {
        RegisterResponse response = registrationService.register(request, resolveClientIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/verify-email")
    public ResponseEntity<MessageResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return ResponseEntity.ok(registrationService.verifyEmail(request.token()));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<MessageResponse> resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        return ResponseEntity.accepted().body(registrationService.resendVerification(request.email()));
    }

    @PostMapping("/login")
    public ResponseEntity<AccessTokenResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        AuthSessionResult result = authService.login(
                request,
                httpRequest.getHeader(HttpHeaders.USER_AGENT),
                resolveClientIp(httpRequest));

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildRefreshCookie(result.rawRefreshToken()).toString())
                .body(new AccessTokenResponse(result.accessToken()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            @CookieValue(name = RefreshCookieHelper.COOKIE_NAME, required = false) String rawRefreshToken,
            HttpServletRequest httpRequest) {
        try {
            AuthSessionResult result = authService.refresh(
                    rawRefreshToken,
                    httpRequest.getHeader(HttpHeaders.USER_AGENT),
                    resolveClientIp(httpRequest));
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildRefreshCookie(result.rawRefreshToken()).toString())
                    .body(new AccessTokenResponse(result.accessToken()));
        } catch (ApiException ex) {
            return ResponseEntity.status(ex.getStatus())
                    .header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildClearCookie().toString())
                    .body(new ApiErrorResponse(ex.getCode(), ex.getMessage(), ex.getDetails()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookieHelper.COOKIE_NAME, required = false) String rawRefreshToken) {
        authService.logout(rawRefreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookieHelper.buildClearCookie().toString())
                .build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.accepted()
                .body(passwordResetService.requestPasswordReset(request, resolveClientIp(httpRequest)));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<MessageResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return ResponseEntity.ok(passwordResetService.resetPassword(request));
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
