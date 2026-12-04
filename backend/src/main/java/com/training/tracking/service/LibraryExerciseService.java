package com.training.tracking.service;

import com.training.tracking.domain.LibraryExercise;
import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.dto.LibraryExerciseRequest;
import com.training.tracking.dto.LibraryPickDto;
import com.training.tracking.repository.LibraryExerciseRepository;
import com.training.tracking.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class LibraryExerciseService {

    /**
     * Matches one search returns. The library holds hundreds of entries with long instructions, so
     * the picker asks for what it shows rather than downloading all of it.
     */
    static final int SEARCH_LIMIT = 50;

    /** Entries one user may keep, so a single account can't fill the database with them. */
    static final int MAX_ENTRIES_PER_USER = 500;

    private final LibraryExerciseRepository repository;
    private final UserRepository userRepository;
    private final ExerciseImageService exerciseImageService;

    public LibraryExerciseService(LibraryExerciseRepository repository,
                                  UserRepository userRepository,
                                  ExerciseImageService exerciseImageService) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.exerciseImageService = exerciseImageService;
    }

    /** Blank filters match everything; an unknown type or block kind matches nothing. */
    @Transactional(readOnly = true)
    public List<LibraryExerciseDto> search(Long userId, String query, String type, String blockKind) {
        String term = escapeLike(query == null ? "" : query.strip().toLowerCase(Locale.ROOT));
        boolean admin = isActiveAdmin(userId);
        return repository.search(userId, LibraryExercise.VISIBILITY_SHARED, "%" + term + "%", term + "%",
                        blankToNull(type), blankToNull(blockKind), PageRequest.of(0, SEARCH_LIMIT))
                .stream()
                .map(e -> toDto(e, userId, admin))
                .toList();
    }

    @Transactional
    public LibraryExerciseDto create(Long userId, LibraryExerciseRequest request) {
        if (repository.countByUserId(userId) >= MAX_ENTRIES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "library full: at most " + MAX_ENTRIES_PER_USER + " entries per user");
        }
        LibraryExercise entry = new LibraryExercise();
        entry.setUserId(userId);
        entry.setCreatedAt(Instant.now());
        return save(userId, entry, request);
    }

    /** Only the owner may change an entry; anyone else's answers 404, like a missing one. */
    @Transactional
    public LibraryExerciseDto update(Long userId, UUID id, LibraryExerciseRequest request) {
        LibraryExercise entry = repository.findByExternalIdAndUserId(id, userId).orElseThrow(LibraryExerciseService::notFound);
        return save(userId, entry, request);
    }

    /**
     * The owner may delete their entry; an active admin may also delete one someone else shared,
     * but never a private one or a built-in one. Copies already in plans stay as they are, and the
     * owner's photos go once neither the plan nor another entry shows them.
     */
    @Transactional
    public void delete(Long userId, UUID id) {
        LibraryExercise entry = repository.findByExternalId(id).orElseThrow(LibraryExerciseService::notFound);
        if (!canRemove(entry, userId, isActiveAdmin(userId))) {
            throw notFound();
        }
        repository.delete(entry);
        repository.flush();
        exerciseImageService.collectOrphans(entry.getUserId());
    }

    /**
     * Replaces the photos of a built-in entry, the one thing about it an admin can change: name and
     * text come from the dataset and the next import would put them back. Only library photos, so a
     * built-in entry never shows anyone's own picture. The caller is an active admin, which
     * {@code /api/admin/**} checks before this runs.
     */
    @Transactional
    public LibraryExerciseDto setLibraryPhotos(Long adminId, UUID id, List<String> rawImageIds) {
        LibraryExercise entry = repository.findByExternalId(id)
                .filter(e -> e.getUserId() == null)
                .orElseThrow(LibraryExerciseService::notFound);
        List<UUID> imageIds = rawImageIds.stream().map(ExerciseImageService::parseId).toList();
        exerciseImageService.requireLibraryPhotos(imageIds);
        entry.setImageIds(new ArrayList<>(imageIds));
        entry.setUpdatedAt(Instant.now());
        repository.saveAndFlush(entry);
        exerciseImageService.collectLibraryOrphans();
        return toDto(entry, adminId, true);
    }

    /**
     * The photos an entry the caller may see brings into their plan. Their own entry's photos are
     * already theirs; anyone else's, library photos included, are copied to them, since a plan only
     * ever holds the user's own pictures. A full photo quota answers 409, as an upload does.
     */
    @Transactional
    public LibraryPickDto pick(Long userId, UUID id) {
        LibraryExercise entry = repository.findByExternalId(id)
                .filter(e -> e.getUserId() == null || e.getUserId().equals(userId)
                        || LibraryExercise.VISIBILITY_SHARED.equals(e.getVisibility()))
                .orElseThrow(LibraryExerciseService::notFound);
        List<UUID> imageIds = userId.equals(entry.getUserId())
                ? entry.getImageIds()
                : exerciseImageService.copyTo(userId, List.copyOf(entry.getImageIds()));
        return new LibraryPickDto(imageIds.stream().map(UUID::toString).toList());
    }

    private LibraryExerciseDto save(Long userId, LibraryExercise entry, LibraryExerciseRequest request) {
        String name = request.name().strip();
        if (repository.nameTaken(userId, name, entry.getId())) {
            throw nameTaken();
        }
        // A copy picked from the library and shared back unchanged would show everyone the same
        // exercise twice. Kept private it's fine; to share it, the user gives it a name of its own.
        if (request.shared() && repository.nameInLibrary(userId, name, LibraryExercise.VISIBILITY_SHARED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "the library already has an exercise with this name; share it under a name of its own");
        }
        if (request.imageIds() != null) {
            List<UUID> imageIds = request.imageIds().stream().map(ExerciseImageService::parseId).toList();
            // Only the caller's own photos, or an entry could hand out a stranger's picture on picking.
            exerciseImageService.requireOwnership(userId, imageIds);
            entry.setImageIds(new ArrayList<>(imageIds));
        }
        entry.setName(name);
        entry.setType(request.type());
        entry.setUni(request.uni());
        entry.setBlockKind(blankToNull(request.blockKind()));
        entry.setSets(request.sets());
        entry.setReps(blankToNull(request.reps() == null ? null : request.reps().strip()));
        entry.setDescription(blankToNull(request.description()));
        entry.setVisibility(request.shared() ? LibraryExercise.VISIBILITY_SHARED : LibraryExercise.VISIBILITY_PRIVATE);
        entry.setUpdatedAt(Instant.now());
        try {
            // Flushed here so a concurrent save of the same name hits the unique index inside this call.
            repository.saveAndFlush(entry);
        } catch (DataIntegrityViolationException e) {
            throw nameTaken();
        }
        exerciseImageService.collectOrphans(userId);
        return toDto(entry, userId, false);
    }

    private boolean isActiveAdmin(Long userId) {
        return userRepository.findById(userId).map(user -> user.isAdmin() && user.isActive()).orElse(false);
    }

    private static boolean canRemove(LibraryExercise entry, Long userId, boolean admin) {
        if (entry.getUserId() == null) {
            return false;
        }
        return entry.getUserId().equals(userId)
                || (admin && LibraryExercise.VISIBILITY_SHARED.equals(entry.getVisibility()));
    }

    /** So a typed {@code %} or {@code _} is searched for, not read as a wildcard. */
    private static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "library entry not found");
    }

    private static ResponseStatusException nameTaken() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "you already have a library entry with this name");
    }

    private static LibraryExerciseDto toDto(LibraryExercise e, Long userId, boolean admin) {
        boolean own = userId.equals(e.getUserId());
        boolean builtIn = e.getUserId() == null;
        // The caller can read these photos: their own, or a built-in entry's library photos.
        boolean readable = own || builtIn;
        return new LibraryExerciseDto(e.getExternalId(), e.getName(), e.getType(), e.isUni(), e.getBlockKind(),
                e.getSets(), e.getReps(), e.getDescription(),
                own,
                builtIn,
                LibraryExercise.VISIBILITY_SHARED.equals(e.getVisibility()),
                canRemove(e, userId, admin),
                e.getImageIds().size(),
                readable ? e.getImageIds().stream().map(UUID::toString).toList() : null);
    }
}
