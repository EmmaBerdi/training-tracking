package com.training.tracking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Tells the account's address that it is about to be deleted, with the link that undoes it. Like
 * {@link EmailChangeMailer} it goes out after the commit and off the request thread, so a mailed
 * link always works and a slow SMTP server holds no database connection.
 */
@Component
public class AccountDeletionMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionMailer.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMAN);

    private final Mailer mailer;
    private final ZoneId zone;
    private final boolean logLink;

    public AccountDeletionMailer(Mailer mailer,
                                 @Value("${app.account-deletion.zone}") ZoneId zone,
                                 @Value("${app.account-deletion.log-link:false}") boolean logLink) {
        this.mailer = mailer;
        this.zone = zone;
        this.logLink = logLink;
    }

    @Async
    @TransactionalEventListener
    public void send(AccountDeletionRequested request) {
        // Local development only, like app.invitation.log-link: the link takes the account over.
        if (!mailer.isConfigured() && logLink) {
            log.warn("No mail host configured; account restore link for {}: {}", request.email(), request.link());
            return;
        }
        var dueAt = request.deletionDueAt().atZone(zone);
        mailer.send(request.email(), Mailer.Kind.ACCOUNT_DELETION, new MailContent(
                "Training: Konto wird gelöscht",
                "Konto wird gelöscht",
                List.of("Hallo,", "dein Training-Konto ist gesperrt und wird ab dem %s endgültig gelöscht, "
                                .formatted(DATE.format(dueAt)) + "mit allen Plänen, Einträgen und Fotos.",
                        "Warst du das nicht? Dann hol dein Konto hier zurück. Dabei setzt du ein neues "
                                + "Passwort, denn wer es gelöscht hat, kennt dein altes."),
                new MailContent.Button("Konto wiederherstellen", request.link()),
                "Der Link funktioniert bis %s, %s Uhr.".formatted(DATE.format(dueAt), TIME.format(dueAt)),
                "Du hast dein Konto selbst gelöscht? Dann musst du nichts tun."));
    }
}
