package com.training.tracking.web;

import com.training.tracking.domain.ExerciseImage;
import com.training.tracking.dto.ExerciseImageDto;
import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.dto.LibraryPhotosRequest;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.ExerciseImageService;
import com.training.tracking.service.LibraryExerciseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Photos of the built-in library entries. Under {@code /api/admin/**}, so only an active admin gets
 * here; see {@code AdminAccess}.
 */
@RestController
@RequestMapping("/api/admin/library")
public class AdminLibraryController {

    private final ExerciseImageService exerciseImageService;
    private final LibraryExerciseService libraryExerciseService;

    public AdminLibraryController(ExerciseImageService exerciseImageService,
                                  LibraryExerciseService libraryExerciseService) {
        this.exerciseImageService = exerciseImageService;
        this.libraryExerciseService = libraryExerciseService;
    }

    /** A library photo, owned by no account; it shows once a built-in entry is given it. */
    @PostMapping("/images")
    @ResponseStatus(HttpStatus.CREATED)
    public ExerciseImageDto upload(@RequestParam("file") MultipartFile file) {
        ExerciseImage image = exerciseImageService.storeLibraryPhoto(file);
        return new ExerciseImageDto(image.getId().toString(), image.getWidth(), image.getHeight());
    }

    @PutMapping("/{id}/images")
    public LibraryExerciseDto setPhotos(@AuthenticationPrincipal UserPrincipal principal,
                                        @PathVariable UUID id,
                                        @Valid @RequestBody LibraryPhotosRequest request) {
        return libraryExerciseService.setLibraryPhotos(principal.id(), id, request.imageIds());
    }
}
