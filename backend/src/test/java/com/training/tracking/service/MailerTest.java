package com.training.tracking.service;

import com.training.tracking.observability.Outcomes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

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

class MailerTest {

    private static final MailContent CONTENT = new MailContent(
            "Training: Test", "Überschrift", List.of("Hallo,", "<b>nicht fett</b> & {{code}}"),
            new MailContent.Code("123456"), "Gültig für 15 Minuten.", "Kleingedrucktes");
    private static final Mailer.Kind KIND = Mailer.Kind.RESET;

    private final JavaMailSender sender = mock(JavaMailSender.class);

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
    void withoutAHostNothingIsSent() {
        Mailer mailer = mailer("", "");

        assertFalse(mailer.isConfigured());
        assertFalse(mailer.send("user@example.com", KIND, CONTENT));
        verify(sender, never()).send(any(MimeMessage.class));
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
                observationRegistry, new SimpleMeterRegistry(), host, "noreply@example.com", fromName);
    }
}
