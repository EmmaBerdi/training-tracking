package com.training.tracking.web;

import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.dto.LibraryExerciseRequest;
import com.training.tracking.dto.LibraryPickDto;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.LibraryExerciseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/library")
public class LibraryExerciseController {

    private final LibraryExerciseService libraryExerciseService;

    public LibraryExerciseController(LibraryExerciseService libraryExerciseService) {
        this.libraryExerciseService = libraryExerciseService;
    }

    @GetMapping
    public List<LibraryExerciseDto> search(@AuthenticationPrincipal UserPrincipal principal,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(required = false) String type,
                                           @RequestParam(required = false) String blockKind) {
        return libraryExerciseService.search(principal.id(), q, type, blockKind);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LibraryExerciseDto create(@AuthenticationPrincipal UserPrincipal principal,
                                     @Valid @RequestBody LibraryExerciseRequest request) {
        return libraryExerciseService.create(principal.id(), request);
    }

    @PutMapping("/{id}")
    public LibraryExerciseDto update(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable UUID id,
                                     @Valid @RequestBody LibraryExerciseRequest request) {
        return libraryExerciseService.update(principal.id(), id, request);
    }

    /** Picking an entry for the plan: hands back its setup photos as the caller's own. */
    @PostMapping("/{id}/pick")
    public LibraryPickDto pick(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return libraryExerciseService.pick(principal.id(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        libraryExerciseService.delete(principal.id(), id);
        return ResponseEntity.noContent().build();
    }
}
