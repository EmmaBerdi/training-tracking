package com.training.tracking;

import com.training.tracking.domain.BlockKind;
import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.BlockKindDto;
import com.training.tracking.dto.BlockKindRequest;
import com.training.tracking.dto.CreateSessionTypeRequest;
import com.training.tracking.dto.DayDto;
import com.training.tracking.dto.PlanDto;
import com.training.tracking.dto.SessionTypeDto;
import com.training.tracking.dto.StateDto;
import com.training.tracking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Own block kinds next to the six defaults, and plans that use them, through the real filter chain. */
@AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BlockKindFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void everyAccountStartsWithTheSixDefaults() {
        TestAccounts.Session session = createAccount("kinds-defaults@example.com");

        List<BlockKindDto> kinds = list(session);

        assertThat(kinds).extracting(BlockKindDto::key).containsExactlyElementsOf(BlockKind.DEFAULT_KEYS);
        assertThat(kinds).extracting(BlockKindDto::label)
                .containsExactly("Hüfte", "Skill", "Kraft", "Explosiv", "Core", "Ausdauer");
        assertThat(kinds).noneMatch(BlockKindDto::custom);
        assertThat(kinds.get(2).color()).isEqualTo("#c6493e");
    }

    @Test
    void anOwnKindCanBeAddedRenamedAndRecoloured() {
        TestAccounts.Session session = createAccount("kinds-own@example.com");

        ResponseEntity<BlockKindDto> created = exchange(session, HttpMethod.POST, "/api/block-kinds",
                new BlockKindRequest(" Plyo ", "#AA00FF"), BlockKindDto.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        BlockKindDto plyo = created.getBody();
        assertThat(plyo.label()).isEqualTo("Plyo");
        assertThat(plyo.color()).isEqualTo("#aa00ff");
        assertThat(plyo.key()).isNull();
        assertThat(plyo.custom()).isTrue();

        BlockKindDto renamed = exchange(session, HttpMethod.PUT, "/api/block-kinds/" + plyo.id(),
                new BlockKindRequest("Sprünge", "#00aa00"), BlockKindDto.class).getBody();

        assertThat(renamed.id()).isEqualTo(plyo.id());
        assertThat(list(session)).last().extracting(BlockKindDto::label, BlockKindDto::color)
                .containsExactly("Sprünge", "#00aa00");
    }

    @Test
    void aLabelAlreadyInTheListOrABadColourIsRefused() {
        TestAccounts.Session session = createAccount("kinds-labels@example.com");
        UUID own = create(session, "Mobility", "#123456");

        assertThat(exchange(session, HttpMethod.POST, "/api/block-kinds",
                new BlockKindRequest("kraft", "#123456"), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exchange(session, HttpMethod.POST, "/api/block-kinds",
                new BlockKindRequest("MOBILITY", "#123456"), String.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exchange(session, HttpMethod.PUT, "/api/block-kinds/" + own,
                new BlockKindRequest("Mobility", "#654321"), String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange(session, HttpMethod.POST, "/api/block-kinds",
                new BlockKindRequest("Rot", "red; background:url(x)"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theDefaultsAndOtherAccountsKindsCantBeChanged() {
        TestAccounts.Session owner = createAccount("kinds-owner@example.com");
        UUID theirs = create(owner, "Geheim", "#000000");
        TestAccounts.Session other = createAccount("kinds-other@example.com");
        UUID kraft = list(other).get(2).id();

        for (UUID id : List.of(kraft, theirs)) {
            assertThat(exchange(other, HttpMethod.PUT, "/api/block-kinds/" + id,
                    new BlockKindRequest("Umbenannt", "#ffffff"), String.class).getStatusCode())
                    .isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(exchange(other, HttpMethod.DELETE, "/api/block-kinds/" + id, null, String.class)
                    .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        assertThat(list(other)).extracting(BlockKindDto::label).doesNotContain("Geheim");
        assertThat(saveState(other, block(null, theirs)).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aPlanCarriesItsKindsByIdAndOlderClientsKeepTheirKeys() {
        TestAccounts.Session session = createAccount("kinds-plan@example.com");
        UUID own = create(session, "Plyo", "#aa00ff");
        UUID kraft = list(session).get(2).id();

        assertThat(saveState(session, block(null, own), block("core", null), block("skill", kraft))
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        List<BlockDto> blocks = state(session).plan().days().getFirst().blocks();
        assertThat(blocks).extracting(BlockDto::kindId).containsExactly(own, list(session).get(4).id(), kraft);
        // An older client reads the key; an own kind has none to give it.
        assertThat(blocks).extracting(BlockDto::kind).containsExactly(null, "core", "kraft");
        assertThat(saveState(session, block(null, null)).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(saveState(session, block(null, UUID.randomUUID())).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aKindStillUsedByABlockCantBeDeleted() {
        TestAccounts.Session session = createAccount("kinds-delete@example.com");
        UUID own = create(session, "Plyo", "#aa00ff");
        saveState(session, block(null, own));

        assertThat(exchange(session, HttpMethod.DELETE, "/api/block-kinds/" + own, null, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        saveState(session, block("kraft", null));
        assertThat(exchange(session, HttpMethod.DELETE, "/api/block-kinds/" + own, null, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(list(session)).hasSize(BlockKind.DEFAULT_KEYS.size());
    }

    @Test
    void managingKindsNeedsALogin() {
        assertThat(restTemplate.getForEntity("/api/block-kinds", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private List<BlockKindDto> list(TestAccounts.Session session) {
        return restTemplate.exchange("/api/block-kinds", HttpMethod.GET, new HttpEntity<>(bearer(session)),
                new ParameterizedTypeReference<List<BlockKindDto>>() { }).getBody();
    }

    private UUID create(TestAccounts.Session session, String label, String color) {
        return exchange(session, HttpMethod.POST, "/api/block-kinds", new BlockKindRequest(label, color),
                BlockKindDto.class).getBody().id();
    }

    private static BlockDto block(String key, UUID kindId) {
        return new BlockDto(key, kindId, "Block", List.of(), null);
    }

    /** Replaces the account's plans with one plan of these blocks. */
    private ResponseEntity<String> saveState(TestAccounts.Session session, BlockDto... blocks) {
        UUID typeId = exchange(session, HttpMethod.POST, "/api/session-types",
                new CreateSessionTypeRequest("Typ " + UUID.randomUUID(), null, null), SessionTypeDto.class)
                .getBody().id();
        DayDto day = new DayDto("ok1", "OK", typeId, "Oberkörper", List.of(blocks));
        return exchange(session, HttpMethod.PUT, "/api/state",
                new StateDto(new PlanDto(List.of(), List.of(day)), List.of(), null), String.class);
    }

    private StateDto state(TestAccounts.Session session) {
        return exchange(session, HttpMethod.GET, "/api/state", null, StateDto.class).getBody();
    }

    private <T> ResponseEntity<T> exchange(TestAccounts.Session session, HttpMethod method, String path,
                                           Object body, Class<T> type) {
        return restTemplate.exchange(path, method, new HttpEntity<>(body, bearer(session)), type);
    }

    private static HttpHeaders bearer(TestAccounts.Session session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return headers;
    }
}
