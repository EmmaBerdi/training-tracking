package com.training.tracking.web;

import com.training.tracking.dto.auth.AcceptInvitationRequest;
import com.training.tracking.dto.auth.AccountRestoreDto;
import com.training.tracking.dto.auth.AccountRestoreTokenRequest;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.InvitationDto;
import com.training.tracking.dto.auth.InvitationTokenRequest;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.dto.auth.PasswordResetConfirmRequest;
import com.training.tracking.dto.auth.PasswordResetRequest;
import com.training.tracking.dto.auth.RestoreAccountRequest;
import com.training.tracking.service.AccountDeletionService;
import com.training.tracking.service.AuthService;
import com.training.tracking.service.AuthSession;
import com.training.tracking.service.InvitationService;
import com.training.tracking.service.PasswordService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final PasswordService passwordService;
    private final InvitationService invitationService;
    private final AccountDeletionService accountDeletionService;
    private final RefreshCookie refreshCookie;

    public AuthController(AuthService authService,
                          PasswordService passwordService,
                          InvitationService invitationService,
                          AccountDeletionService accountDeletionService,
                          RefreshCookie refreshCookie) {
        this.authService = authService;
        this.passwordService = passwordService;
        this.invitationService = invitationService;
        this.accountDeletionService = accountDeletionService;
        this.refreshCookie = refreshCookie;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                              @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return withCookie(authService.login(request, userAgent));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return withCookie(authService.refresh(refreshToken, userAgent));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear()).build();
    }

    /** Always 202, whether or not the address has an account. */
    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordService.requestReset(request.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordService.confirmReset(request.email(), request.code(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitation/lookup")
    public InvitationDto lookupInvitation(@Valid @RequestBody InvitationTokenRequest request) {
        return invitationService.lookup(request.token());
    }

    @PostMapping("/invitation/accept")
    public ResponseEntity<AuthResponse> acceptInvitation(
            @Valid @RequestBody AcceptInvitationRequest request,
            @CookieValue(name = RefreshCookie.NAME, required = false) String previousRefreshToken,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        AuthSession session = invitationService.accept(request, userAgent);
        // The new account's cookie replaces the old one, so nothing could end that session later.
        authService.logout(previousRefreshToken);
        return withCookie(session);
    }

    @PostMapping("/account-restore/lookup")
    public AccountRestoreDto lookupAccountRestore(@Valid @RequestBody AccountRestoreTokenRequest request) {
        return accountDeletionService.lookup(request.token());
    }

    @PostMapping("/account-restore/confirm")
    public ResponseEntity<AuthResponse> confirmAccountRestore(
            @Valid @RequestBody RestoreAccountRequest request,
            @CookieValue(name = RefreshCookie.NAME, required = false) String previousRefreshToken,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        AuthSession session = accountDeletionService.restore(request.token(), request.newPassword(), userAgent);
        // As after accepting an invitation: the restored account's cookie replaces whatever was there.
        authService.logout(previousRefreshToken);
        return withCookie(session);
    }

    private ResponseEntity<AuthResponse> withCookie(AuthSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.issue(session.refreshToken()))
                .body(session.response());
    }
}
