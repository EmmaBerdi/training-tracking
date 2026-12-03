package com.training.tracking;

import com.training.tracking.domain.LibraryExercise;
import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.repository.LibraryExerciseRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.service.LibraryImporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Searching the exercise library, and the import that fills it on startup. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LibraryFlowTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LibraryExerciseRepository libraryExerciseRepository;

    @Autowired
    private LibraryImporter libraryImporter;

    @Test
    void theImportedLibraryIsSearchable() {
        TestAccounts.Session session = createAccount("library-search@example.com");

        List<LibraryExerciseDto> plank = search(session, "?q={q}", "PLANK");

        assertThat(plank).isNotEmpty();
        // Names starting with the term come before ones that only contain it.
        assertThat(plank.get(0).name()).isEqualTo("Plank");
        assertThat(plank.get(0).type()).isEqualTo("sek");
        assertThat(plank.get(0).description()).isNotBlank();
        assertThat(plank).extracting(LibraryExerciseDto::name).allMatch(name -> name.toLowerCase().contains("plank"));
    }

    @Test
    void filtersNarrowTheMatchesAndResultsAreCapped() {
        TestAccounts.Session session = createAccount("library-filter@example.com");

        List<LibraryExerciseDto> bands = search(session, "?type=band");
        List<LibraryExerciseDto> explosive = search(session, "?blockKind=explosiv");

        assertThat(bands).isNotEmpty().allMatch(e -> e.type().equals("band"));
        assertThat(explosive).isNotEmpty().allMatch(e -> e.blockKind().equals("explosiv"));
        assertThat(search(session, "")).hasSize(50);
        assertThat(search(session, "?type=nonsense")).isEmpty();
    }

    @Test
    void wildcardsAreSearchedForLiterally() {
        TestAccounts.Session session = createAccount("library-like@example.com");

        assertThat(search(session, "?q={q}", "%")).isEmpty();
        assertThat(search(session, "?q={q}", "_")).isEmpty();
    }

    @Test
    void othersSeeAUsersEntriesOnlyOnceShared() {
        TestAccounts.Session owner = createAccount("library-owner@example.com");
        TestAccounts.Session other = createAccount("library-other@example.com");
        Long ownerId = userRepository.findByNormalizedEmail("library-owner@example.com").orElseThrow().getId();
        own(ownerId, "Zqx Privat Übung", LibraryExercise.VISIBILITY_PRIVATE);
        own(ownerId, "Zqx Geteilt Übung", LibraryExercise.VISIBILITY_SHARED);

        assertThat(search(owner, "?q={q}", "zqx")).extracting(LibraryExerciseDto::name)
                .containsExactly("Zqx Geteilt Übung", "Zqx Privat Übung");
        assertThat(search(other, "?q={q}", "zqx")).extracting(LibraryExerciseDto::name)
                .containsExactly("Zqx Geteilt Übung");
    }

    @Test
    void searchingNeedsALogin() {
        assertThat(restTemplate.getForEntity("/api/library", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void rerunningTheImportRestoresTheSnapshotAndDropsWhatItNoLongerHas() {
        long imported = libraryExerciseRepository.findAllBySource(LibraryExercise.SOURCE_FREE_EXERCISE_DB).size();
        LibraryExercise plank = libraryExerciseRepository.findAllBySource(LibraryExercise.SOURCE_FREE_EXERCISE_DB)
                .stream().filter(e -> e.getSourceRef().equals("Plank")).findFirst().orElseThrow();
        plank.setName("Brett");
        libraryExerciseRepository.save(plank);
        LibraryExercise gone = new LibraryExercise();
        gone.setSource(LibraryExercise.SOURCE_FREE_EXERCISE_DB);
        gone.setSourceRef("No_Longer_In_The_Dataset");
        gone.setName("No Longer In The Dataset");
        gone.setType("bw");
        gone.setCreatedAt(Instant.now());
        gone.setUpdatedAt(Instant.now());
        libraryExerciseRepository.save(gone);

        libraryImporter.run(null);

        assertThat(libraryExerciseRepository.findById(plank.getId()).orElseThrow().getName()).isEqualTo("Plank");
        assertThat(libraryExerciseRepository.findById(gone.getId())).isEmpty();
        assertThat(libraryExerciseRepository.findAllBySource(LibraryExercise.SOURCE_FREE_EXERCISE_DB)).hasSize((int) imported);
    }

    private TestAccounts.Session createAccount(String email) {
        TestAccounts.create(userRepository, passwordEncoder, email, "password");
        return TestAccounts.login(restTemplate, email, "password");
    }

    private void own(Long userId, String name, String visibility) {
        LibraryExercise entry = new LibraryExercise();
        entry.setUserId(userId);
        entry.setVisibility(visibility);
        entry.setName(name);
        entry.setType("kg");
        entry.setCreatedAt(Instant.now());
        entry.setUpdatedAt(Instant.now());
        libraryExerciseRepository.save(entry);
    }

    /** {@code vars} fill the query's {placeholders}, encoded once: a literal % or _ reaches the server as typed. */
    private List<LibraryExerciseDto> search(TestAccounts.Session session, String query, Object... vars) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        ResponseEntity<LibraryExerciseDto[]> res = restTemplate.exchange(
                "/api/library" + query, HttpMethod.GET, new HttpEntity<>(headers), LibraryExerciseDto[].class, vars);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return List.of(res.getBody());
    }
}
