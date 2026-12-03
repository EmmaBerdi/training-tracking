package com.training.tracking.service;

import com.training.tracking.domain.LibraryExercise;
import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.repository.LibraryExerciseRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class LibraryExerciseService {

    /**
     * Matches one search returns. The library holds hundreds of entries with long instructions, so
     * the picker asks for what it shows rather than downloading all of it.
     */
    static final int SEARCH_LIMIT = 50;

    private final LibraryExerciseRepository repository;

    public LibraryExerciseService(LibraryExerciseRepository repository) {
        this.repository = repository;
    }

    /** Blank filters match everything; an unknown type or block kind matches nothing. */
    @Transactional(readOnly = true)
    public List<LibraryExerciseDto> search(Long userId, String query, String type, String blockKind) {
        String term = escapeLike(query == null ? "" : query.strip().toLowerCase(Locale.ROOT));
        return repository.search(userId, LibraryExercise.VISIBILITY_SHARED, "%" + term + "%", term + "%",
                        blankToNull(type), blankToNull(blockKind), PageRequest.of(0, SEARCH_LIMIT))
                .stream()
                .map(LibraryExerciseService::toDto)
                .toList();
    }

    /** So a typed {@code %} or {@code _} is searched for, not read as a wildcard. */
    private static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static LibraryExerciseDto toDto(LibraryExercise e) {
        return new LibraryExerciseDto(e.getId(), e.getName(), e.getType(), e.isUni(), e.getBlockKind(),
                e.getSets(), e.getReps(), e.getDescription());
    }
}
