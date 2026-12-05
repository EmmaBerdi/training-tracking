package com.training.tracking.service;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/** Sends the app's mails in {@link MailLayout}, as HTML with a plain-text alternative. */
@Component
public class Mailer {

    private static final Logger log = LoggerFactory.getLogger(Mailer.class);
    private static final String UTF_8 = StandardCharsets.UTF_8.name();
    /** A span of its own for the SMTP round trip, and a timer of the same name. */
    public static final String OBSERVATION = "mail.send";
    static final String KIND = "kind";
    static final String OUTCOME = "outcome";
    static final String SENT = "sent";
    static final String FAILED = "failed";

    /** What a mail is for: the {@code kind} label of {@code mail.send}. */
    public enum Kind {
        RESET("reset"),
        INVITATION("invitation"),
        EMAIL_CHANGE("email_change"),
        EMAIL_CHANGE_NOTICE("email_change_notice");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    private final ObjectProvider<JavaMailSender> mailSender;
    private final MailLayout layout;
    private final ObservationRegistry observationRegistry;
    // Checked here rather than left to Boot: an empty MAIL_HOST still sets spring.mail.host, and Boot
    // then creates a sender that fails on first use.
    private final String host;
    private final String from;
    private final String fromName;

    public Mailer(ObjectProvider<JavaMailSender> mailSender,
                  MailLayout layout,
                  ObservationRegistry observationRegistry,
                  MeterRegistry meterRegistry,
                  @Value("${spring.mail.host:}") String host,
                  @Value("${app.mail.from:}") String from,
                  @Value("${app.mail.from-name:}") String fromName) {
        this.mailSender = mailSender;
        this.layout = layout;
        this.observationRegistry = observationRegistry;
        this.host = host;
        this.from = from;
        this.fromName = fromName;
        registerTimersAtZero(meterRegistry);
    }

    /**
     * The timer the observation records into, registered up front for every kind and outcome, as
     * {@link com.training.tracking.observability.LabeledCounter} does for counters: a series that
     * first shows up at 1 has no {@code increase()}, so the first failed mail after a restart would
     * slip past the "Mail failing" alert.
     */
    private static void registerTimersAtZero(MeterRegistry meterRegistry) {
        for (Kind kind : Kind.values()) {
            for (String outcome : List.of(SENT, FAILED)) {
                Timer.builder(OBSERVATION)
                        .tag(KIND, kind.label())
                        .tag(OUTCOME, outcome)
                        .register(meterRegistry);
            }
        }
    }

    /** Whether there is a mail host to send to; without one {@link #send} delivers nothing. */
    public boolean isConfigured() {
        return StringUtils.hasText(host) && mailSender.getIfAvailable() != null;
    }

    /**
     * Failures are logged, not thrown: most mails go out after the commit on another thread, with
     * no request left to answer, and an invitation's caller acts on the returned flag instead.
     *
     * @return whether the mail server took the mail; an admin is then told to pass a link on by hand
     */
    public boolean send(String to, Kind kind, MailContent content) {
        if (!isConfigured()) {
            log.warn("No mail host configured; mail \"{}\" was not delivered", content.subject());
            return false;
        }
        // Neither recipient nor subject goes on it: the one is personal data, and the trace already
        // shows which request sent the mail.
        Observation observation = Observation.createNotStarted(OBSERVATION, observationRegistry)
                .lowCardinalityKeyValue(KIND, kind.label())
                .start();
        boolean sent = false;
        try (Observation.Scope ignored = observation.openScope()) {
            sent = deliver(mailSender.getIfAvailable(), to, content, observation);
            return sent;
        } finally {
            observation.lowCardinalityKeyValue(OUTCOME, sent ? SENT : FAILED).stop();
        }
    }

    private boolean deliver(JavaMailSender sender, String to, MailContent content, Observation observation) {
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, UTF_8);
            if (StringUtils.hasText(from)) {
                if (StringUtils.hasText(fromName)) {
                    helper.setFrom(from, fromName);
                } else {
                    helper.setFrom(from);
                }
            }
            helper.setTo(to);
            helper.setSubject(content.subject());
            // RFC 3834: tells out-of-office and other auto-responders not to answer.
            message.setHeader("Auto-Submitted", "auto-generated");
            // A bare multipart/alternative rather than MimeMessageHelper's mixed/related nesting:
            // there are no attachments or inline images to hold.
            MimeMultipart alternative = new MimeMultipart("alternative");
            alternative.addBodyPart(part(layout.text(content), "plain"));
            alternative.addBodyPart(part(layout.html(content), "html"));
            message.setContent(alternative);
            sender.send(message);
            return true;
        } catch (MailException | MessagingException | UnsupportedEncodingException e) {
            observation.error(e);
            // Neither the address nor the exception itself: SMTP replies tend to repeat the
            // recipient, and the message of every exception in the chain would end up in the log.
            log.error("Could not send mail \"{}\": {} caused by {}, SMTP reply code {}", content.subject(),
                    e.getClass().getName(), NestedExceptionUtils.getMostSpecificCause(e).getClass().getName(),
                    smtpReplyCode(e));
            return false;
        }
    }

    /** The first reply code the server sent with the failure, or "none" if it never answered. */
    static String smtpReplyCode(Exception e) {
        Deque<Throwable> pending = new ArrayDeque<>(List.of(e));
        while (!pending.isEmpty()) {
            Throwable next = pending.pop();
            switch (next) {
                case SMTPSendFailedException smtp -> {
                    return String.valueOf(smtp.getReturnCode());
                }
                case SMTPAddressFailedException smtp -> {
                    return String.valueOf(smtp.getReturnCode());
                }
                case SMTPSenderFailedException smtp -> {
                    return String.valueOf(smtp.getReturnCode());
                }
                // A rejected message isn't the cause but sits among the failed messages.
                case MailSendException send -> pending.addAll(Arrays.asList(send.getMessageExceptions()));
                default -> {
                }
            }
            if (next.getCause() != null) {
                pending.add(next.getCause());
            }
        }
        return "none";
    }

    private static MimeBodyPart part(String body, String subtype) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setText(body, UTF_8, subtype);
        return part;
    }
}
