package com.training.tracking.web;

import com.training.tracking.dto.LibraryExerciseDto;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.LibraryExerciseService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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
}
