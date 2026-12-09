package com.training.tracking;

import com.training.tracking.domain.ExerciseImage;
import com.training.tracking.domain.LibraryExercise;
import com.training.tracking.domain.User;
import com.training.tracking.dto.ExerciseImageDto;
import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.dto.LibraryExerciseRequest;
import com.training.tracking.dto.LibraryPhotosRequest;
import com.training.tracking.dto.LibraryPickDto;
import com.training.tracking.repository.ExerciseImageRepository;
import com.training.tracking.repository.LibraryExerciseRepository;
import com.training.tracking.repository.UserRepository;
import com.training.tracking.service.ExerciseImageService;
import com.training.tracking.service.LibraryImporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The exercise library: searching it, users' own and shared entries, their photos, the admins'
 * photos on built-in entries, and the import that fills it.
 */
@AutoConfigureTestRestTemplate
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

    @Autowired
    private ExerciseImageService exerciseImageService;

    @Autowired
    private ExerciseImageRepository exerciseImageRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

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
    void searchingAndCreatingNeedALogin() {
        assertThat(restTemplate.getForEntity("/api/library", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.postForEntity("/api/library", entry("Ohne Login", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void anOwnerCreatesSharesEditsAndDeletesAnEntry() {
        TestAccounts.Session owner = createAccount("library-crud@example.com");
        TestAccounts.Session other = createAccount("library-crud-other@example.com");

        ResponseEntity<LibraryExerciseDto> created = send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("  Qwv Kniebeuge  ", "kg", true, "kraft", 4, " 6-8 ", "Tief runter.", false, null),
                LibraryExerciseDto.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        LibraryExerciseDto entry = created.getBody();
        assertThat(entry).extracting(LibraryExerciseDto::name, LibraryExerciseDto::reps, LibraryExerciseDto::sets,
                        LibraryExerciseDto::uni, LibraryExerciseDto::own, LibraryExerciseDto::shared,
                        LibraryExerciseDto::removable)
                .containsExactly("Qwv Kniebeuge", "6-8", 4, true, true, false, true);
        assertThat(search(other, "?q={q}", "qwv")).isEmpty();

        ResponseEntity<LibraryExerciseDto> shared = send(owner, HttpMethod.PUT, "/api/library/" + entry.id(),
                entry("Qwv Kniebeuge tief", true), LibraryExerciseDto.class);
        assertThat(shared.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(search(other, "?q={q}", "qwv")).singleElement()
                .extracting(LibraryExerciseDto::name, LibraryExerciseDto::own, LibraryExerciseDto::shared,
                        LibraryExerciseDto::removable)
                .containsExactly("Qwv Kniebeuge tief", false, true, false);

        assertThat(send(owner, HttpMethod.DELETE, "/api/library/" + entry.id(), null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(search(owner, "?q={q}", "qwv")).isEmpty();
    }

    @Test
    void nobodyElseChangesOrDeletesAnEntry() {
        TestAccounts.Session owner = createAccount("library-guard@example.com");
        TestAccounts.Session other = createAccount("library-guard-other@example.com");
        UUID sharedId = send(owner, HttpMethod.POST, "/api/library", entry("Qgd Geteilt", true),
                LibraryExerciseDto.class).getBody().id();
        UUID builtInId = search(other, "?q={q}", "plank").get(0).id();

        assertThat(send(other, HttpMethod.PUT, "/api/library/" + sharedId, entry("Übernommen", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(other, HttpMethod.DELETE, "/api/library/" + sharedId, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(other, HttpMethod.PUT, "/api/library/" + builtInId, entry("Brett", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(other, HttpMethod.DELETE, "/api/library/" + builtInId, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(search(owner, "?q={q}", "qgd")).extracting(LibraryExerciseDto::name).containsExactly("Qgd Geteilt");
    }

    @Test
    void anAdminRemovesSharedEntriesButNotPrivateOrBuiltInOnes() {
        TestAccounts.Session owner = createAccount("library-admin-owner@example.com");
        UUID sharedId = send(owner, HttpMethod.POST, "/api/library", entry("Qad Geteilt", true),
                LibraryExerciseDto.class).getBody().id();
        UUID privateId = send(owner, HttpMethod.POST, "/api/library", entry("Qad Privat", false),
                LibraryExerciseDto.class).getBody().id();
        User adminUser = TestAccounts.create(userRepository, passwordEncoder, "library-admin@example.com", "password");
        adminUser.setAdmin(true);
        userRepository.save(adminUser);
        TestAccounts.Session admin = TestAccounts.login(restTemplate, "library-admin@example.com", "password");
        UUID builtInId = search(admin, "?q={q}", "plank").get(0).id();

        assertThat(search(admin, "?q={q}", "qad")).singleElement()
                .extracting(LibraryExerciseDto::own, LibraryExerciseDto::removable).containsExactly(false, true);
        assertThat(search(admin, "?q={q}", "plank").get(0).removable()).isFalse();
        assertThat(send(admin, HttpMethod.PUT, "/api/library/" + sharedId, entry("Umbenannt", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(admin, HttpMethod.DELETE, "/api/library/" + privateId, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(admin, HttpMethod.DELETE, "/api/library/" + builtInId, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(send(admin, HttpMethod.DELETE, "/api/library/" + sharedId, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(search(owner, "?q={q}", "qad")).extracting(LibraryExerciseDto::name).containsExactly("Qad Privat");
    }

    @Test
    void namesAreUniquePerOwnerOnly() {
        TestAccounts.Session owner = createAccount("library-names@example.com");
        TestAccounts.Session other = createAccount("library-names-other@example.com");
        send(owner, HttpMethod.POST, "/api/library", entry("Qnm Rudern", false), LibraryExerciseDto.class);
        UUID secondId = send(owner, HttpMethod.POST, "/api/library", entry("Qnm Ziehen", false),
                LibraryExerciseDto.class).getBody().id();

        assertThat(send(owner, HttpMethod.POST, "/api/library", entry("QNM RUDERN", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(send(owner, HttpMethod.PUT, "/api/library/" + secondId, entry("qnm rudern", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(send(owner, HttpMethod.PUT, "/api/library/" + secondId, entry("Qnm Ziehen", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(send(other, HttpMethod.POST, "/api/library", entry("Qnm Rudern", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        // A built-in entry's name is free for a private own one; sharing it is refused, see below.
        assertThat(send(owner, HttpMethod.POST, "/api/library", entry("Plank", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    /** A copy picked from the library and shared back unchanged would show everyone the same exercise twice. */
    @Test
    void aNameEveryoneAlreadySeesCannotBeSharedAgain() {
        TestAccounts.Session first = createAccount("library-dup-first@example.com");
        TestAccounts.Session second = createAccount("library-dup-second@example.com");
        send(first, HttpMethod.POST, "/api/library", entry("Qdp Rudern", true), LibraryExerciseDto.class);
        UUID privateCopy = send(second, HttpMethod.POST, "/api/library", entry("air bike", false),
                LibraryExerciseDto.class).getBody().id();

        // A built-in name, in any case, whether created shared or switched to shared later.
        assertThat(send(second, HttpMethod.POST, "/api/library", entry("AIR BIKE ", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(send(second, HttpMethod.PUT, "/api/library/" + privateCopy, entry("air bike", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        // Another user's shared name.
        assertThat(send(second, HttpMethod.POST, "/api/library", entry("qdp rudern", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        // Renamed, it is an exercise of its own and may be shared.
        assertThat(send(second, HttpMethod.PUT, "/api/library/" + privateCopy, entry("Air Bike langsam", true),
                String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        // An owner keeps sharing their own entry when they save it again.
        assertThat(send(first, HttpMethod.POST, "/api/library", entry("Qdp Rudern 2", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID firstShared = search(first, "?q={q}", "qdp rudern").stream()
                .filter(e -> e.name().equals("Qdp Rudern")).findFirst().orElseThrow().id();
        assertThat(send(first, HttpMethod.PUT, "/api/library/" + firstShared, entry("Qdp Rudern", true), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void invalidEntriesAreRefused() {
        TestAccounts.Session owner = createAccount("library-invalid@example.com");

        assertThat(send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Timer", "interval", false, null, 3, null, null, false, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest(" ", "kg", false, null, 3, null, null, false, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Viele", "kg", false, null, 100, null, null, false, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Yoga", "kg", false, "yoga", 3, null, null, false, null), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void photosTravelWithAnEntryAsCopiesForEveryoneElse() throws IOException {
        TestAccounts.Session owner = createAccount("library-photo-owner@example.com");
        TestAccounts.Session other = createAccount("library-photo-other@example.com");
        Long ownerId = userRepository.findByNormalizedEmail("library-photo-owner@example.com").orElseThrow().getId();
        UUID photo = photo(ownerId);
        UUID entryId = send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Qph Rudern", "kg", false, null, 3, "8", null, true, List.of(photo.toString())),
                LibraryExerciseDto.class).getBody().id();

        assertThat(search(owner, "?q={q}", "qph")).singleElement()
                .extracting(LibraryExerciseDto::imageCount, LibraryExerciseDto::imageIds)
                .containsExactly(1, List.of(photo.toString()));
        assertThat(search(other, "?q={q}", "qph")).singleElement()
                .extracting(LibraryExerciseDto::imageCount, LibraryExerciseDto::imageIds)
                .containsExactly(1, null);

        List<String> ownPick = pick(owner, entryId).imageIds();
        List<String> otherPick = pick(other, entryId).imageIds();

        assertThat(ownPick).containsExactly(photo.toString());
        assertThat(otherPick).hasSize(1).doesNotContain(photo.toString());
        assertThat(send(other, HttpMethod.GET, "/api/exercise-images/" + otherPick.get(0), null, byte[].class)
                .getBody()).isEqualTo(exerciseImageRepository.findById(photo).orElseThrow().getData());
        assertThat(send(other, HttpMethod.GET, "/api/exercise-images/" + photo, null, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anEntryTakesOnlyTheCallersOwnPhotos() throws IOException {
        TestAccounts.Session other = createAccount("library-photo-thief@example.com");
        createAccount("library-photo-victim@example.com");
        Long victimId = userRepository.findByNormalizedEmail("library-photo-victim@example.com").orElseThrow().getId();

        assertThat(send(other, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Qth Fremd", "kg", false, null, 3, "8", null, true,
                        List.of(photo(victimId).toString())), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anEntryKeepsItsPhotosThroughTheSweepUntilItIsDeleted() throws IOException {
        TestAccounts.Session owner = createAccount("library-photo-sweep@example.com");
        Long ownerId = userRepository.findByNormalizedEmail("library-photo-sweep@example.com").orElseThrow().getId();
        UUID photo = photo(ownerId);
        UUID entryId = send(owner, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Qsw Dips", "bw", false, null, 3, "8", null, false, List.of(photo.toString())),
                LibraryExerciseDto.class).getBody().id();
        // Past the upload grace, so only the library's reference keeps it.
        ExerciseImage stored = exerciseImageRepository.findById(photo).orElseThrow();
        stored.setCreatedAt(Instant.now().minus(Duration.ofDays(8)));
        exerciseImageRepository.save(stored);

        transactionTemplate.executeWithoutResult(status -> exerciseImageService.collectOrphans(ownerId));
        assertThat(exerciseImageRepository.findById(photo)).isPresent();

        // An update without imageIds keeps them.
        send(owner, HttpMethod.PUT, "/api/library/" + entryId, entry("Qsw Dips", false), String.class);
        assertThat(search(owner, "?q={q}", "qsw").get(0).imageIds()).containsExactly(photo.toString());

        send(owner, HttpMethod.DELETE, "/api/library/" + entryId, null, String.class);
        assertThat(exerciseImageRepository.findById(photo)).isEmpty();
    }

    @Test
    void someoneElsesPrivateEntryCannotBePicked() {
        TestAccounts.Session owner = createAccount("library-pick-owner@example.com");
        TestAccounts.Session other = createAccount("library-pick-other@example.com");
        UUID privateId = send(owner, HttpMethod.POST, "/api/library", entry("Qpk Privat", false),
                LibraryExerciseDto.class).getBody().id();
        UUID builtInId = search(other, "?q={q}", "plank").get(0).id();

        assertThat(send(other, HttpMethod.POST, "/api/library/" + privateId + "/pick", null, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(pick(other, builtInId).imageIds()).isEmpty();
    }

    @Test
    void anAdminGivesABuiltInEntryPhotosEveryoneCanSeeAndPick() {
        TestAccounts.Session admin = createAdmin("library-photo-admin@example.com");
        TestAccounts.Session user = createAccount("library-photo-user@example.com");
        UUID airBike = builtIn("Air_Bike");
        String photo = uploadLibraryPhoto(admin).getBody().id();

        ResponseEntity<LibraryExerciseDto> set = send(admin, HttpMethod.PUT, "/api/admin/library/" + airBike + "/images",
                new LibraryPhotosRequest(List.of(photo)), LibraryExerciseDto.class);

        assertThat(set.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exerciseImageRepository.findById(UUID.fromString(photo)).orElseThrow().getUserId()).isNull();
        LibraryExerciseDto seen = search(user, "?q={q}", "air bike").stream()
                .filter(e -> e.id().equals(airBike)).findFirst().orElseThrow();
        assertThat(seen).extracting(LibraryExerciseDto::builtIn, LibraryExerciseDto::imageCount,
                LibraryExerciseDto::imageIds).containsExactly(true, 1, List.of(photo));
        assertThat(send(user, HttpMethod.GET, "/api/exercise-images/" + photo, null, byte[].class).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        List<String> copies = pick(user, airBike).imageIds();
        assertThat(copies).hasSize(1).doesNotContain(photo);
        assertThat(exerciseImageRepository.findById(UUID.fromString(copies.get(0))).orElseThrow().getUserId())
                .isEqualTo(userRepository.findByNormalizedEmail("library-photo-user@example.com").orElseThrow().getId());
    }

    @Test
    void onlyAdminsManageLibraryPhotos() {
        TestAccounts.Session user = createAccount("library-photo-member@example.com");
        UUID squat = builtIn("Barbell_Squat");

        assertThat(uploadLibraryPhoto(user).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(send(user, HttpMethod.PUT, "/api/admin/library/" + squat + "/images",
                new LibraryPhotosRequest(List.of()), String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void libraryPhotosStayOnBuiltInEntriesAndOutOfPlans() throws IOException {
        TestAccounts.Session admin = createAdmin("library-photo-guard@example.com");
        TestAccounts.Session user = createAccount("library-photo-guard-user@example.com");
        Long adminId = userRepository.findByNormalizedEmail("library-photo-guard@example.com").orElseThrow().getId();
        Long userId = userRepository.findByNormalizedEmail("library-photo-guard-user@example.com").orElseThrow().getId();
        UUID squat = builtIn("Barbell_Squat");
        UUID sharedId = send(user, HttpMethod.POST, "/api/library", entry("Qlg Geteilt", true),
                LibraryExerciseDto.class).getBody().id();
        String libraryPhoto = uploadLibraryPhoto(admin).getBody().id();

        // A user's entry is not the admin's to illustrate.
        assertThat(send(admin, HttpMethod.PUT, "/api/admin/library/" + sharedId + "/images",
                new LibraryPhotosRequest(List.of(libraryPhoto)), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        // A built-in entry shows library photos only, never an account's own.
        assertThat(send(admin, HttpMethod.PUT, "/api/admin/library/" + squat + "/images",
                new LibraryPhotosRequest(List.of(photo(adminId).toString())), String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        // Neither a user's entry nor a plan takes a library photo directly; picking copies it.
        assertThat(send(user, HttpMethod.POST, "/api/library",
                new LibraryExerciseRequest("Qlg Mit Foto", "kg", false, null, 3, "8", null, false, List.of(libraryPhoto)),
                String.class).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> exerciseImageService.requireOwnership(userId, List.of(UUID.fromString(libraryPhoto))))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void aLibraryPhotoGoesOnceNoBuiltInEntryShowsIt() {
        TestAccounts.Session admin = createAdmin("library-photo-sweep-admin@example.com");
        UUID abRoller = builtIn("Ab_Roller");
        UUID kept = UUID.fromString(uploadLibraryPhoto(admin).getBody().id());
        UUID dropped = UUID.fromString(uploadLibraryPhoto(admin).getBody().id());
        UUID neverUsed = UUID.fromString(uploadLibraryPhoto(admin).getBody().id());
        send(admin, HttpMethod.PUT, "/api/admin/library/" + abRoller + "/images",
                new LibraryPhotosRequest(List.of(kept.toString(), dropped.toString())), String.class);
        // Past the upload grace, so only an entry's reference keeps them.
        for (UUID id : List.of(kept, dropped, neverUsed)) {
            ExerciseImage image = exerciseImageRepository.findById(id).orElseThrow();
            image.setCreatedAt(Instant.now().minus(Duration.ofDays(1)));
            exerciseImageRepository.save(image);
        }

        send(admin, HttpMethod.PUT, "/api/admin/library/" + abRoller + "/images",
                new LibraryPhotosRequest(List.of(kept.toString())), String.class);

        assertThat(exerciseImageRepository.findById(kept)).isPresent();
        assertThat(exerciseImageRepository.findById(dropped)).isEmpty();
        assertThat(exerciseImageRepository.findById(neverUsed)).isEmpty();
    }

    @Test
    void aFullLibraryRefusesMore() {
        TestAccounts.Session owner = createAccount("library-full@example.com");
        Long ownerId = userRepository.findByNormalizedEmail("library-full@example.com").orElseThrow().getId();
        for (int i = 0; i < 500; i++) {
            own(ownerId, "Qfl " + i, LibraryExercise.VISIBILITY_PRIVATE);
        }

        assertThat(send(owner, HttpMethod.POST, "/api/library", entry("Qfl Eine zu viel", false), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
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

    private TestAccounts.Session createAdmin(String email) {
        User user = TestAccounts.create(userRepository, passwordEncoder, email, "password");
        user.setAdmin(true);
        userRepository.save(user);
        return TestAccounts.login(restTemplate, email, "password");
    }

    /** The built-in entry imported under the dataset's id {@code sourceRef}. */
    private UUID builtIn(String sourceRef) {
        return libraryExerciseRepository.findAllBySource(LibraryExercise.SOURCE_FREE_EXERCISE_DB).stream()
                .filter(e -> e.getSourceRef().equals(sourceRef))
                .findFirst().orElseThrow().getExternalId();
    }

    private ResponseEntity<ExerciseImageDto> uploadLibraryPhoto(TestAccounts.Session session) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(out.toByteArray()) {
            @Override
            public String getFilename() {
                return "setup.jpg";
            }
        });
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        return restTemplate.exchange("/api/admin/library/images", HttpMethod.POST, new HttpEntity<>(form, headers),
                ExerciseImageDto.class);
    }

    /** A stored photo of the user's, as an upload leaves it. */
    private UUID photo(Long userId) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB), "jpeg", out);
        return exerciseImageService.store(userId,
                new MockMultipartFile("file", "setup.jpg", "image/jpeg", out.toByteArray())).getId();
    }

    private LibraryPickDto pick(TestAccounts.Session session, UUID entryId) {
        ResponseEntity<LibraryPickDto> res = send(session, HttpMethod.POST, "/api/library/" + entryId + "/pick", null,
                LibraryPickDto.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return res.getBody();
    }

    private static LibraryExerciseRequest entry(String name, boolean shared) {
        return new LibraryExerciseRequest(name, "kg", false, null, 3, "8", null, shared, null);
    }

    private <T> ResponseEntity<T> send(TestAccounts.Session session, HttpMethod method, String path, Object body,
                                       Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(session.accessToken());
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), type);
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
