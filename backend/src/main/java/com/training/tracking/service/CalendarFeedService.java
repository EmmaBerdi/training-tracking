package com.training.tracking.service;

import com.training.tracking.domain.CalendarFeed;
import com.training.tracking.domain.Day;
import com.training.tracking.domain.PlannedSession;
import com.training.tracking.domain.SessionType;
import com.training.tracking.domain.User;
import com.training.tracking.dto.CalendarFeedDto;
import com.training.tracking.dto.PlannedSessionDto;
import com.training.tracking.repository.CalendarFeedRepository;
import com.training.tracking.repository.DayRepository;
import com.training.tracking.repository.SessionTypeRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The read-only .ics feed of an account's planned sessions, for subscribing in Proton, Google or
 * Apple Calendar. Those calendars fetch it from their own servers without a login, so the link
 * carries a random token instead of the JWT; making a new link revokes the old one.
 */
@Service
public class CalendarFeedService {

    /** How far the feed reaches; listByRange caps the whole window at a year. */
    static final int DAYS_BACK = 30;
    static final int DAYS_AHEAD = 180;
    /** Sessions carry no duration, but a calendar needs an end to draw a timed event. */
    static final Duration SESSION_LENGTH = Duration.ofHours(1);

    private final CalendarFeedRepository calendarFeedRepository;
    private final UserRepository userRepository;
    private final PlannedSessionService plannedSessionService;
    private final SessionTypeRepository sessionTypeRepository;
    private final DayRepository dayRepository;
    private final JwtService jwtService;
    private final String publicUrl;
    private final ZoneId zone;
    private final SecureRandom random = new SecureRandom();

    public CalendarFeedService(CalendarFeedRepository calendarFeedRepository,
                               UserRepository userRepository,
                               PlannedSessionService plannedSessionService,
                               SessionTypeRepository sessionTypeRepository,
                               DayRepository dayRepository,
                               JwtService jwtService,
                               @Value("${app.public-url}") String publicUrl,
                               @Value("${app.calendar-feed.zone}") ZoneId zone) {
        this.calendarFeedRepository = calendarFeedRepository;
        this.userRepository = userRepository;
        this.plannedSessionService = plannedSessionService;
        this.sessionTypeRepository = sessionTypeRepository;
        this.dayRepository = dayRepository;
        this.jwtService = jwtService;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.zone = zone;
    }

    /** The account's feed without its link, which only {@link #create} can show. */
    @Transactional(readOnly = true)
    public Optional<CalendarFeedDto> find(Long userId) {
        return calendarFeedRepository.findByUserId(userId)
                .map(feed -> new CalendarFeedDto(null, feed.getCreatedAt()));
    }

    /** A fresh link; the account's earlier one stops working. */
    @Transactional
    public CalendarFeedDto create(Long userId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        calendarFeedRepository.deleteAllByUserId(userId);
        CalendarFeed feed = new CalendarFeed();
        feed.setUserId(userId);
        feed.setTokenHash(jwtService.hashToken(token));
        feed.setCreatedAt(Instant.now());
        calendarFeedRepository.save(feed);

        // In the path rather than a fragment like an invitation link: the calendar's server has to
        // send it. That leaves it in the nginx and Cloudflare logs, which a feed link can afford —
        // it only reads, and a new one retires it.
        return new CalendarFeedDto(publicUrl + "/api/calendar/" + token + ".ics", feed.getCreatedAt());
    }

    @Transactional
    public void revoke(Long userId) {
        calendarFeedRepository.deleteAllByUserId(userId);
    }

    /**
     * The feed behind a link. One answer for every reason it fails — unknown, replaced, revoked, or
     * the account switched off — so a link can't be used to probe accounts.
     */
    public String render(String token) {
        Long userId = calendarFeedRepository.findByTokenHash(jwtService.hashToken(token))
                .map(CalendarFeed::getUserId)
                .filter(id -> userRepository.findById(id).filter(User::isActive).isPresent())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "calendar feed not found"));

        LocalDate today = LocalDate.now(zone);
        List<PlannedSessionDto> sessions =
                plannedSessionService.listByRange(userId, today.minusDays(DAYS_BACK), today.plusDays(DAYS_AHEAD));
        Map<UUID, String> typeLabels = sessionTypeRepository.findAllByUserIdIsNullOrUserId(userId).stream()
                .collect(Collectors.toMap(SessionType::getExternalId, SessionType::getLabel));
        Map<String, String> planTitles = dayRepository.findAllByUserIdOrderByPosition(userId).stream()
                .collect(Collectors.toMap(Day::getDayKey, Day::getTitle));

        Instant now = Instant.now();
        String uidDomain = URI.create(publicUrl).getHost();
        IcsWriter ics = new IcsWriter()
                .line("BEGIN", "VCALENDAR")
                .line("VERSION", "2.0")
                .line("PRODID", "-//Training Tracking//Calendar Feed//DE")
                .line("CALSCALE", "GREGORIAN")
                .line("METHOD", "PUBLISH")
                .text("X-WR-CALNAME", "Training")
                // Hints for Apple and Outlook; Proton and Google keep their own refresh schedule.
                .line("REFRESH-INTERVAL;VALUE=DURATION", "PT1H")
                .line("X-PUBLISHED-TTL", "PT1H");
        for (PlannedSessionDto session : sessions) {
            if (PlannedSession.STATUS_SKIPPED.equals(session.status())) {
                continue;
            }
            writeEvent(ics, session, typeLabels, planTitles, now, uidDomain);
        }
        return ics.line("END", "VCALENDAR").build();
    }

    private void writeEvent(IcsWriter ics, PlannedSessionDto session, Map<UUID, String> typeLabels,
                            Map<String, String> planTitles, Instant now, String uidDomain) {
        LocalDate date = LocalDate.parse(session.date());
        ics.line("BEGIN", "VEVENT")
                .line("UID", "planned-session-" + session.id() + "@" + uidDomain)
                .instant("DTSTAMP", now);
        if (session.time() == null) {
            ics.date("DTSTART", date).date("DTEND", date.plusDays(1));
        } else {
            Instant start = date.atTime(LocalTime.parse(session.time())).atZone(zone).toInstant();
            ics.instant("DTSTART", start).instant("DTEND", start.plus(SESSION_LENGTH));
        }
        String type = typeLabels.getOrDefault(session.sessionTypeId(), "Training");
        String plan = session.dayId() == null ? null : planTitles.get(session.dayId());
        ics.text("SUMMARY", plan == null ? type : type + " – " + plan);
        if (session.notes() != null && !session.notes().isBlank()) {
            ics.text("DESCRIPTION", session.notes());
        }
        ics.line("URL", publicUrl).line("END", "VEVENT");
    }
}
