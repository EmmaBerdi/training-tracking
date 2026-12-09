package com.training.tracking.service;

import com.training.tracking.observability.Outcomes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class MailerTest {

    private static final MailContent CONTENT = new MailContent(
            "Training: Test", "Überschrift", List.of("Hallo,", "<b>nicht fett</b> & {{code}}"),
            new MailContent.Code("123456"), "Gültig für 15 Minuten.", "Kleingedrucktes");
    private static final Mailer.Kind KIND = Mailer.Kind.RESET;

    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    @Test
    void everyKindAndOutcomeIsTimedFromZero() {
        mailer("smtp.example.com", "");

        var timers = meterRegistry.find(Mailer.OBSERVATION).timers();
        assertTrue(timers.stream().allMatch(timer -> timer.count() == 0));
        List<String> series = timers.stream()
                .map(timer -> timer.getId().getTag(Mailer.KIND) + "/" + timer.getId().getTag(Outcomes.LABEL))
                .sorted()
                .toList();
        assertEquals(List.of("account_deletion/error", "account_deletion/success", "email_change/error",
                "email_change/success", "email_change_notice/error", "email_change_notice/success",
                "invitation/error", "invitation/success", "reset/error", "reset/success"), series);
    }

    @Test
    void sendsHtmlWithPlainTextAlternativeFromTheNamedSender() throws Exception {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        assertTrue(mailer("smtp.example.com", "NOREPLY Berdi racing").send("user@example.com", KIND, CONTENT));

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage message = captor.getValue();
        // What the transport does before sending; it writes the parts' Content-Type headers.
        message.saveChanges();
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertEquals("noreply@example.com", from.getAddress());
        assertEquals("NOREPLY Berdi racing", from.getPersonal());
        assertEquals("Training: Test", message.getSubject());
        assertEquals("auto-generated", message.getHeader("Auto-Submitted", null));

        MimeMultipart parts = (MimeMultipart) message.getContent();
        assertTrue(parts.getContentType().startsWith("multipart/alternative"));
        assertEquals(2, parts.getCount());
        assertTrue(parts.getBodyPart(0).isMimeType("text/plain"));
        assertTrue(parts.getBodyPart(1).isMimeType("text/html"));

        String text = (String) parts.getBodyPart(0).getContent();
        assertTrue(text.contains("123456"));
        assertTrue(text.contains("<b>nicht fett</b> & {{code}}"));

        String html = (String) parts.getBodyPart(1).getContent();
        assertTrue(html.contains(">123456</td>"));
        assertTrue(html.contains("&lt;b&gt;nicht fett&lt;/b&gt; &amp; {{code}}"));
        assertFalse(html.contains("<b>"));
        assertTrue(html.contains("Überschrift"));

        assertTrue(text.contains("Bei Fragen schreib an hilfe@example.com."));
        assertTrue(html.contains("<a href=\"mailto:hilfe@example.com\""));
    }

    @Test
    void aButtonLinksToItsAddressAndSpellsItOutInBothParts() {
        MailLayout layout = new MailLayout("");
        MailContent invitation = new MailContent("Training: Einladung", "Eingeladen", List.of("Hallo,"),
                new MailContent.Button("Passwort setzen", "https://example.com/?invite=a&b"),
                "Gültig für 7 Tage.", "Kleingedrucktes");

        String html = layout.html(invitation);
        assertTrue(html.contains("<a href=\"https://example.com/?invite=a&amp;b\""));
        assertTrue(html.contains(">Passwort setzen</a>"));
        assertFalse(html.contains("letter-spacing:10px"));

        String text = layout.text(invitation);
        assertTrue(text.contains("Passwort setzen:\nhttps://example.com/?invite=a&b"));
    }

    @Test
    void withoutAContactTheFooterNamesNone() {
        MailLayout layout = new MailLayout("");

        assertFalse(layout.text(CONTENT).contains("Bei Fragen"));
        assertFalse(layout.html(CONTENT).contains("mailto:"));
    }

    @Test
    void withoutANameTheBareAddressIsTheSender() throws Exception {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        mailer("smtp.example.com", "").send("user@example.com", KIND, CONTENT);

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        assertEquals("noreply@example.com", InternetAddress.toString(captor.getValue().getFrom()));
    }

    @Test
    void withoutAHostNothingIsSent(CapturedOutput output) {
        Mailer mailer = mailer("", "");

        assertFalse(mailer.isConfigured());
        assertFalse(mailer.send("user@example.com", KIND, CONTENT));
        verify(sender, never()).send(any(MimeMessage.class));
        assertTrue(output.getAll().contains("mail \"Training: Test\" was not delivered"));
        assertFalse(output.getAll().contains("user@example.com"));
    }

    @Test
    void aRejectedMailIsLoggedWithTheReplyCodeButNotTheAddress(CapturedOutput output) throws Exception {
        MimeMessage message = new MimeMessage((Session) null);
        when(sender.createMimeMessage()).thenReturn(message);
        var rejected = new SMTPAddressFailedException(new InternetAddress("user@example.com"),
                "RCPT TO:<user@example.com>", 550, "550 5.1.1 <user@example.com>: Recipient address rejected");
        doThrow(new MailSendException(Map.<Object, Exception>of(message, rejected)))
                .when(sender).send(any(MimeMessage.class));

        assertFalse(mailer("smtp.example.com", "").send("user@example.com", KIND, CONTENT));

        assertTrue(output.getAll().contains("Could not send mail \"Training: Test\""));
        assertTrue(output.getAll().contains("SMTP reply code 550"));
        assertFalse(output.getAll().contains("user@example.com"));
    }

    @Test
    void anUnreachableServerHasNoReplyCode() {
        var failure = new MailSendException("Mail server connection failed",
                new MessagingException("Could not connect", new ConnectException("refused")));

        assertEquals("none", Mailer.smtpReplyCode(failure));
    }

    @Test
    void aSendIsObservedWithoutRecipientOrSubject() {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        List<Observation.Context> observed = new ArrayList<>();

        mailer("smtp.example.com", "", recordingRegistry(observed)).send("user@example.com", KIND, CONTENT);

        assertEquals(1, observed.size());
        Observation.Context context = observed.get(0);
        assertEquals(Mailer.OBSERVATION, context.getName());
        assertNull(context.getError());
        assertEquals("reset", context.getLowCardinalityKeyValue(Mailer.KIND).getValue());
        assertEquals(Outcomes.SUCCESS, context.getLowCardinalityKeyValue(Outcomes.LABEL).getValue());
        assertTrue(context.getAllKeyValues().stream()
                .noneMatch(kv -> kv.getValue().contains("user@example.com") || kv.getValue().contains("Training")));
    }

    @Test
    void aFailedSendMarksItsObservation() {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("refused")).when(sender).send(any(MimeMessage.class));
        List<Observation.Context> observed = new ArrayList<>();

        assertFalse(mailer("smtp.example.com", "", recordingRegistry(observed)).send("user@example.com", KIND, CONTENT));

        assertEquals(1, observed.size());
        assertTrue(observed.get(0).getError() instanceof MailSendException);
        assertEquals(Outcomes.ERROR, observed.get(0).getLowCardinalityKeyValue(Outcomes.LABEL).getValue());
    }

    private static ObservationRegistry recordingRegistry(List<Observation.Context> observed) {
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }

            @Override
            public void onStop(Observation.Context context) {
                observed.add(context);
            }
        });
        return registry;
    }

    private Mailer mailer(String host, String fromName) {
        return mailer(host, fromName, ObservationRegistry.NOOP);
    }

    private Mailer mailer(String host, String fromName, ObservationRegistry observationRegistry) {
        var beans = new StaticListableBeanFactory(Map.of("mailSender", sender));
        return new Mailer(beans.getBeanProvider(JavaMailSender.class), new MailLayout("hilfe@example.com"),
                observationRegistry, meterRegistry, host, "noreply@example.com", fromName);
    }
}
