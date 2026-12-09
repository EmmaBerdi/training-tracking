package com.training.tracking.web;

import com.training.tracking.dto.CalendarFeedDto;
import com.training.tracking.dto.auth.AccountSessionDto;
import com.training.tracking.dto.auth.ChangeDisplayNameRequest;
import com.training.tracking.dto.auth.ChangeDisplayNameResponse;
import com.training.tracking.dto.auth.ChangeEmailRequest;
import com.training.tracking.dto.auth.ChangeEmailResponse;
import com.training.tracking.dto.auth.ChangePasswordRequest;
import com.training.tracking.dto.auth.ConfirmEmailChangeRequest;
import com.training.tracking.dto.auth.DeleteAccountRequest;
import com.training.tracking.dto.auth.ResetAccountDataRequest;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.AccountDeletionService;
import com.training.tracking.service.AccountResetService;
import com.training.tracking.service.AccountService;
import com.training.tracking.service.AccountSessionService;
import com.training.tracking.service.AuthService;
import com.training.tracking.service.CalendarFeedService;
import com.training.tracking.service.EmailChangeService;
import com.training.tracking.service.PasswordService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Calls on the logged-in user's own account. Deliberately outside /api/auth, which is open to
 * anonymous callers: everything here needs the bearer token.
 */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final PasswordService passwordService;
    private final AuthService authService;
    private final EmailChangeService emailChangeService;
    private final CalendarFeedService calendarFeedService;
    private final AccountService accountService;
    private final AccountSessionService accountSessionService;
    private final AccountDeletionService accountDeletionService;
    private final AccountResetService accountResetService;
    private final RefreshCookie refreshCookie;

    public AccountController(PasswordService passwordService,
                             AuthService authService,
                             EmailChangeService emailChangeService,
                             CalendarFeedService calendarFeedService,
                             AccountService accountService,
                             AccountSessionService accountSessionService,
                             AccountDeletionService accountDeletionService,
                             AccountResetService accountResetService,
                             RefreshCookie refreshCookie) {
        this.passwordService = passwordService;
        this.authService = authService;
        this.emailChangeService = emailChangeService;
        this.calendarFeedService = calendarFeedService;
        this.accountService = accountService;
        this.accountSessionService = accountSessionService;
        this.accountDeletionService = accountDeletionService;
        this.accountResetService = accountResetService;
        this.refreshCookie = refreshCookie;
    }

    /**
     * Locks the account for deletion and mails a link that undoes it until the grace period is over
     * (app.account-deletion.grace). The cookie's path is /api/auth, but clearing it needs no read.
     */
    @DeleteMapping
    public ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal UserPrincipal principal,
                                              @Valid @RequestBody DeleteAccountRequest request) {
        accountDeletionService.request(principal.id(), request.password());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear()).build();
    }

    /** Deletes everything the account trained with, at once and for good; it stays signed in. */
    @PostMapping("/reset")
    public ResponseEntity<Void> resetData(@AuthenticationPrincipal UserPrincipal principal,
                                          @Valid @RequestBody ResetAccountDataRequest request) {
        accountResetService.reset(principal.id(), request.password());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/display-name")
    public ChangeDisplayNameResponse changeDisplayName(@AuthenticationPrincipal UserPrincipal principal,
                                                       @Valid @RequestBody ChangeDisplayNameRequest request) {
        return new ChangeDisplayNameResponse(
                accountService.changeDisplayName(principal.id(), request.displayName()));
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal UserPrincipal principal,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        passwordService.changePassword(principal.id(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal UserPrincipal principal) {
        authService.logoutAll(principal.id());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/sessions")
    public List<AccountSessionDto> sessions(@AuthenticationPrincipal UserPrincipal principal) {
        return accountSessionService.list(principal.id(), principal.sessionId());
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> revokeSession(@AuthenticationPrincipal UserPrincipal principal,
                                              @PathVariable UUID id) {
        accountSessionService.revoke(principal.id(), principal.sessionId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/email/request")
    public ResponseEntity<Void> requestEmailChange(@AuthenticationPrincipal UserPrincipal principal,
                                                   @Valid @RequestBody ChangeEmailRequest request) {
        emailChangeService.requestChange(principal.id(), request.newEmail(), request.currentPassword());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/email/confirm")
    public ChangeEmailResponse confirmEmailChange(@AuthenticationPrincipal UserPrincipal principal,
                                                  @Valid @RequestBody ConfirmEmailChangeRequest request) {
        return emailChangeService.confirmChange(principal.id(), request.code());
    }

    /** 200 without the link, which can't be shown again; 204 when the account has no feed. */
    @GetMapping("/calendar-feed")
    public ResponseEntity<CalendarFeedDto> calendarFeed(@AuthenticationPrincipal UserPrincipal principal) {
        return calendarFeedService.find(principal.id())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/calendar-feed")
    public CalendarFeedDto createCalendarFeed(@AuthenticationPrincipal UserPrincipal principal) {
        return calendarFeedService.create(principal.id());
    }

    @DeleteMapping("/calendar-feed")
    public ResponseEntity<Void> revokeCalendarFeed(@AuthenticationPrincipal UserPrincipal principal) {
        calendarFeedService.revoke(principal.id());
        return ResponseEntity.noContent().build();
    }
}
