package com.training.tracking.service;

import com.training.tracking.domain.Invitation;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AcceptInvitationRequest;
import com.training.tracking.dto.auth.InvitationDto;
import com.training.tracking.repository.InvitationRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * One-time links that let an admin-created account set its first password. A link works once, only
 * for its own account, until it expires or a newer one is issued for the same account.
 */
@Service
public class InvitationService {

    static final Duration VALID_FOR = Duration.ofDays(7);

    /** A link that is stored but not mailed yet. {@code userExternalId} is what a log line names. */
    record Issued(Long invitationId, UUID userExternalId, String email, String link, Instant expiresAt) {
    }

    private final InvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthService authService;
    private final InvitationMailer mailer;
    private final String publicUrl;
    private final SecureRandom random = new SecureRandom();

    public InvitationService(InvitationRepository invitationRepository,
                             UserRepository userRepository,
                             PasswordEncoder passwordEncoder,
                             JwtService jwtService,
                             AuthService authService,
                             InvitationMailer mailer,
                             @Value("${app.public-url}") String publicUrl) {
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authService = authService;
        this.mailer = mailer;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /**
     * Stores a fresh link for an invited account, which retires every earlier one. Runs in the
     * caller's transaction; {@link #mail} it only once that has committed, so a mailed link always
     * works and a slow mail server holds no database connection.
     */
    Issued issue(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = Instant.now();
        Invitation invitation = new Invitation();
        invitation.setUserId(user.getId());
        invitation.setTokenHash(jwtService.hashToken(token));
        invitation.setExpiresAt(now.plus(VALID_FOR));
        invitation.setCreatedAt(now);
        invitationRepository.save(invitation);

        // A fragment rather than a query parameter: the browser never sends it, so the token stays
        // out of the access logs of nginx and Cloudflare.
        String link = publicUrl + "/#invite=" + token;
        return new Issued(invitation.getId(), user.getExternalId(), user.getEmail(), link, invitation.getExpiresAt());
    }

    /** @return false when the admin has to pass the link on by hand */
    boolean mail(Issued issued) {
        return mailer.send(issued.email(), issued.link(), VALID_FOR);
    }

    /** Takes back a link that never reached anyone, so the account counts as having none open. */
    void withdraw(Issued issued) {
        invitationRepository.deleteById(issued.invitationId());
    }

    /** Whether the account's newest link would still be accepted. */
    boolean hasOpenInvitation(Long userId) {
        return invitationRepository.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId)
                .filter(InvitationService::isOpen)
                .isPresent();
    }

    @Transactional(readOnly = true)
    public InvitationDto lookup(String token) {
        User user = findOpen(token).user();
        return new InvitationDto(user.getEmail(), user.getDisplayName());
    }

    @Transactional
    public AuthSession accept(AcceptInvitationRequest request, String userAgent) {
        OpenInvitation open = findOpen(request.token());
        Instant now = Instant.now();
        open.invitation().setUsedAt(now);
        invitationRepository.save(open.invitation());

        User user = open.user();
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setStatus(User.STATUS_ACTIVE);
        if (StringUtils.hasText(request.displayName())) {
            user.setDisplayName(request.displayName().trim());
        }
        user.setLastLoginAt(now);
        userRepository.save(user);
        return authService.issueTokens(user, userAgent);
    }

    private record OpenInvitation(Invitation invitation, User user) {
    }

    /** One answer for every reason a link fails, so it can't be used to probe accounts. */
    private OpenInvitation findOpen(String token) {
        Invitation invitation = invitationRepository.findByTokenHash(jwtService.hashToken(token))
                .filter(InvitationService::isOpen)
                .orElseThrow(InvitationService::invalidInvitation);
        boolean newest = invitationRepository.findFirstByUserIdOrderByCreatedAtDescIdDesc(invitation.getUserId())
                .map(latest -> latest.getId().equals(invitation.getId()))
                .orElse(false);
        if (!newest) {
            throw invalidInvitation();
        }
        User user = userRepository.findById(invitation.getUserId())
                .filter(u -> User.STATUS_INVITED.equals(u.getStatus()))
                .orElseThrow(InvitationService::invalidInvitation);
        return new OpenInvitation(invitation, user);
    }

    private static boolean isOpen(Invitation invitation) {
        return invitation.getUsedAt() == null && invitation.getExpiresAt().isAfter(Instant.now());
    }

    private static ResponseStatusException invalidInvitation() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid or expired invitation");
    }
}
