package com.training.tracking;

import com.training.tracking.domain.Day;
import com.training.tracking.domain.SessionType;
import com.training.tracking.domain.User;
import com.training.tracking.dto.CalendarFeedDto;
import com.training.tracking.dto.CreatePlannedSessionRequest;
import com.training.tracking.dto.PlannedSessionDto;
import com.training.tracking.dto.UpdateStatusRequest;
import com.training.tracking.repository.DayRepository;
import com.training.tracking.repository.SessionTypeRepository;
import com.training.tracking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;

/** The subscribable feed and the account calls around it, through the real filter chain. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CalendarFeedFlowTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Zurich");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SessionTypeRepository sessionTypeRepository;

    @Autowired
    private DayRepository dayRepository;

    @Test
    void feedListsTheAccountsOwnSessionsWithoutTheSkippedOnes() {
        TestAccounts.Session session = createAccount("feed-own@example.com");
        Long userId = userRepository.findByNormalizedEmail("feed-own@example.com").orElseThrow().getId();
        SessionType kraft = sessionType(userId, "Kraft");
        plan(userId, kraft, "ok1", "Oberkörper");
        LocalDate tomorrow = LocalDate.now(ZONE).plusDays(1);
        LocalDate later = tomorrow.plusDays(2);
        planSession(session, new CreatePlannedSessionRequest(
                tomorrow.toString(), "18:00", kraft.getExternalId(), "ok1", "Rücken, locker; danach Sauna"));
        planSession(session, new CreatePlannedSessionRequest(later.toString(), null, kraft.getExternalId(), null, null));
        PlannedSessionDto skipped = planSession(session, new CreatePlannedSessionRequest(
                tomorrow.toString(), "07:00", kraft.getExternalId(), null, "übersprungen"));
        put(session, "/api/planned-sessions/" + skipped.id() + "/status", new UpdateStatusRequest("skipped", null));

        TestAccounts.Session other = createAccount("feed-other@example.com");
        Long otherId = userRepository.findByNormalizedEmail("feed-other@example.com").orElseThrow().getId();
        planSession(other, new CreatePlannedSessionRequest(
                tomorrow.toString(), "18:00", sessionType(otherId, "Fremdlauf").getExternalId(), null, null));

        ResponseEntity<String> res = restTemplate.getForEntity(feedPath(createFeed(session)), String.class);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(res.getHeaders().getContentType().toString()).startsWith("text/calendar");
        assertThat(res.getHeaders().getCacheControl()).contains("no-store");
        String ics = res.getBody().replace("\r\n ", "");
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics).contains("SUMMARY:Kraft – Oberkörper\r\n");
        assertThat(ics).contains("DTSTART:" + utc(tomorrow, 18) + "\r\n");
        assertThat(ics).contains("DTEND:" + utc(tomorrow, 19) + "\r\n");
        assertThat(ics).contains("DESCRIPTION:Rücken\\, locker\\; danach Sauna\r\n");
        assertThat(ics).contains("DTSTART;VALUE=DATE:" + basic(later) + "\r\n");
        assertThat(ics).contains("DTEND;VALUE=DATE:" + basic(later.plusDays(1)) + "\r\n");
        assertThat(ics).doesNotContain("übersprungen").doesNotContain("Fremdlauf");
        assertThat(ics.split("BEGIN:VEVENT", -1)).hasSize(3);
    }

    @Test
    void aNewLinkRetiresTheOldOneAndRevokingEndsTheFeed() {
        TestAccounts.Session session = createAccount("feed-rotate@example.com");
        assertThat(exchange(session, HttpMethod.GET, String.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        String first = feedPath(createFeed(session));
        String second = feedPath(createFeed(session));

        assertThat(restTemplate.getForEntity(first, String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.getForEntity(second, String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<CalendarFeedDto> status = exchange(session, HttpMethod.GET, CalendarFeedDto.class);
        assertThat(status.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(status.getBody().url()).isNull();
        assertThat(status.getBody().createdAt()).isNotNull();

        assertThat(exchange(session, HttpMethod.DELETE, Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(restTemplate.getForEntity(second, String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange(session, HttpMethod.GET, String.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void aDeactivatedAccountsFeedIsGone() {
        TestAccounts.Session session = createAccount("feed-deactivated@example.com");
        String path = feedPath(createFeed(session));

        User user = userRepository.findByNormalizedEmail("feed-deactivated@example.com").orElseThrow();
        user.setStatus(User.STATUS_DEACTIVATED);
        userRepository.save(user);

        assertThat(restTemplate.getForEntity(path, String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anUnknownTokenIsNotFoundAndManagingTheFeedNeedsALogin() {
        assertThat(restTemplate.getForEntity("/api/calendar/not-a-token.ics", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(restTemplate.postForEntity("/api/account/calendar-feed", null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.getForEntity("/api/account/calendar-feed", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private SessionType sessionType(Long userId, String label) {
        SessionType type = new SessionType();
        type.setUserId(userId);
        type.setLabel(label);
        type.setCreatedAt(Instant.now());
        return sessionTypeRepository.save(type);
    }

    private void plan(Long userId, SessionType type, String dayKey, String title) {
        Day day = new Day();
        day.setUserId(userId);
        day.setDayKey(dayKey);
        day.setShortLabel(dayKey);
        day.setSessionTypeId(type.getId());
        day.setTitle(title);
        dayRepository.save(day);
    }

    private PlannedSessionDto planSession(TestAccounts.Session session, CreatePlannedSessionRequest request) {
        ResponseEntity<PlannedSessionDto> res = restTemplate.postForEntity(
                "/api/planned-sessions", new HttpEntity<>(request, bearer(session)), PlannedSessionDto.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody();
    }

    private void put(TestAccounts.Session session, String path, Object body) {
        ResponseEntity<String> res = restTemplate.exchange(
                path, HttpMethod.PUT, new HttpEntity<>(body, bearer(session)), String.class);
        assertThat(res.getStatusCode().is2xxSuccessful()).isTrue();
    }

    private CalendarFeedDto createFeed(TestAccounts.Session session) {
        ResponseEntity<CalendarFeedDto> res = exchange(session, HttpMethod.POST, CalendarFeedDto.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return res.getBody();
    }

    private <T> ResponseEntity<T> exchange(TestAccounts.Session session, HttpMethod method, Class<T> type) {
        return restTemplate.exchange("/api/account/calendar-feed", method, new HttpEntity<>(bearer(session)), type);
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }

    /** The link points at APP_PUBLIC_URL; the test server only needs its path. */
    private static String feedPath(CalendarFeedDto feed) {
        return URI.create(feed.url()).getPath();
    }

    private static String utc(LocalDate date, int hour) {
        return DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
                .format(date.atTime(hour, 0).atZone(ZONE).withZoneSameInstant(ZoneOffset.UTC));
    }

    private static String basic(LocalDate date) {
        return DateTimeFormatter.BASIC_ISO_DATE.format(date);
    }
}
