package com.training.tracking;

import com.training.tracking.domain.AccountRestoreToken;
import com.training.tracking.domain.User;
import com.training.tracking.dto.auth.AccountRestoreDto;
import com.training.tracking.dto.auth.AccountRestoreTokenRequest;
import com.training.tracking.dto.auth.AuthResponse;
import com.training.tracking.dto.auth.LoginRequest;
import com.training.tracking.dto.auth.RestoreAccountRequest;
import com.training.tracking.repository.AccountRestoreTokenRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.web.RefreshCookie;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A user deleting their own account and getting it back, through the real filter chain like AuthFlowTest. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.mail.host=localhost")
class AccountDeletionFlowTest {

    private static final Pattern LINK = Pattern.compile("http://localhost:5500/#restore=([A-Za-z0-9_-]+)");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRestoreTokenRepository restoreTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private JavaMailSender mailSender;

    @BeforeEach
    void mockSenderBuildsRealMessages() {
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
    }

    @Test
    void deletingLocksTheAccountAndMailsALinkThatRestoresItUnderANewPassword() throws MessagingException {
        TestAccounts.Session other = createAccount("delete-restore@example.com");
        TestAccounts.Session session = TestAccounts.login(restTemplate, "delete-restore@example.com", "password");

        ResponseEntity<String> deleted = delete(session, "password");
        assertEquals(HttpStatus.NO_CONTENT, deleted.getStatusCode());
        assertEquals(0, TestAccounts.refreshCookie(deleted).getMaxAge());
        User user = userRepository.findByNormalizedEmail("delete-restore@example.com").orElseThrow();
        assertEquals(User.STATUS_DELETION_PENDING, user.getStatus());
        assertThat(user.getDeletionDueAt()).isBetween(Instant.now().plus(Duration.ofDays(7)).minusSeconds(60),
                Instant.now().plus(Duration.ofDays(7)));

        // Every session ends, and the old password no longer signs in.
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, session).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, TestAccounts.refresh(restTemplate, other).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, login("delete-restore@example.com", "password").getStatusCode());

        MimeMessage mail = lastMail(1);
        assertEquals("delete-restore@example.com", InternetAddress.toString(mail.getRecipients(Message.RecipientType.TO)));
        String token = tokenIn(mail);

        ResponseEntity<AccountRestoreDto> lookup = restTemplate.postForEntity("/api/auth/account-restore/lookup",
                new AccountRestoreTokenRequest(token), AccountRestoreDto.class);
        assertEquals(HttpStatus.OK, lookup.getStatusCode());
        assertEquals("delete-restore@example.com", lookup.getBody().email());
        assertEquals(user.getDeletionDueAt(), lookup.getBody().deletionDueAt());

        ResponseEntity<AuthResponse> restored = restore(token, "new-password", AuthResponse.class);
        assertEquals(HttpStatus.OK, restored.getStatusCode());
        assertEquals("delete-restore@example.com", restored.getBody().email());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, TestAccounts.session(restored)).getStatusCode());
        user = userRepository.findByNormalizedEmail("delete-restore@example.com").orElseThrow();
        assertEquals(User.STATUS_ACTIVE, user.getStatus());
        assertNull(user.getDeletionDueAt());

        assertEquals(HttpStatus.UNAUTHORIZED, login("delete-restore@example.com", "password").getStatusCode());
        assertEquals(HttpStatus.OK, login("delete-restore@example.com", "new-password").getStatusCode());
        // The link works once.
        assertEquals(HttpStatus.BAD_REQUEST, restore(token, "another-password", String.class).getStatusCode());
    }

    @Test
    void wrongPasswordDeletesNothing() {
        TestAccounts.Session session = createAccount("delete-wrong@example.com");

        ResponseEntity<String> res = delete(session, "not-the-password");

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals(User.STATUS_ACTIVE,
                userRepository.findByNormalizedEmail("delete-wrong@example.com").orElseThrow().getStatus());
        assertEquals(HttpStatus.OK, TestAccounts.refresh(restTemplate, session).getStatusCode());
        verify(mailSender, after(500).never()).send(any(MimeMessage.class));
    }

    @Test
    void anAccountAlreadyBeingDeletedCannotBeDeletedAgain() {
        TestAccounts.Session session = createAccount("delete-twice@example.com");
        assertEquals(HttpStatus.NO_CONTENT, delete(session, "password").getStatusCode());

        // The access token outlives the revoked refresh tokens for a few minutes.
        assertEquals(HttpStatus.CONFLICT, delete(session, "password").getStatusCode());
        lastMail(1);
    }

    @Test
    void expiredLinkRestoresNothing() {
        TestAccounts.Session session = createAccount("delete-expired@example.com");
        delete(session, "password");
        String token = tokenIn(lastMail(1));
        Long userId = userRepository.findByNormalizedEmail("delete-expired@example.com").orElseThrow().getId();
        for (AccountRestoreToken stored : restoreTokenRepository.findAll()) {
            if (stored.getUserId().equals(userId)) {
                stored.setExpiresAt(Instant.now().minusSeconds(1));
                restoreTokenRepository.save(stored);
            }
        }

        assertEquals(HttpStatus.BAD_REQUEST, restore(token, "new-password", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.postForEntity("/api/auth/account-restore/lookup",
                new AccountRestoreTokenRequest(token), String.class).getStatusCode());
        assertEquals(User.STATUS_DELETION_PENDING,
                userRepository.findByNormalizedEmail("delete-expired@example.com").orElseThrow().getStatus());
    }

    @Test
    void unknownLinkAndShortPasswordAreRejected() {
        assertEquals(HttpStatus.BAD_REQUEST, restore("no-such-token", "new-password", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restore("no-such-token", "short", String.class).getStatusCode());
    }

    @Test
    void withoutTokenIsUnauthorized() {
        ResponseEntity<String> res = restTemplate.exchange("/api/account", HttpMethod.DELETE,
                new HttpEntity<>(Map.of("password", "password")), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private ResponseEntity<String> login(String email, String password) {
        return restTemplate.postForEntity("/api/auth/login", new LoginRequest(email, password), String.class);
    }

    private ResponseEntity<String> delete(TestAccounts.Session session, String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return restTemplate.exchange("/api/account", HttpMethod.DELETE,
                new HttpEntity<>(Map.of("password", password), headers), String.class);
    }

    private <T> ResponseEntity<T> restore(String token, String newPassword, Class<T> type) {
        return restTemplate.postForEntity("/api/auth/account-restore/confirm",
                new RestoreAccountRequest(token, newPassword), type);
    }

    /** The newest of the {@code sent} mails so far, waiting for it since they go out on another thread. */
    private MimeMessage lastMail(int sent) {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, timeout(5000).times(sent)).send(captor.capture());
        return captor.getValue();
    }

    private static String tokenIn(MimeMessage mail) {
        try {
            String text = (String) ((MimeMultipart) mail.getContent()).getBodyPart(0).getContent();
            Matcher matcher = LINK.matcher(text);
            assertTrue(matcher.find(), "mail carries the restore link");
            return matcher.group(1);
        } catch (IOException | MessagingException e) {
            throw new AssertionError(e);
        }
    }
}
