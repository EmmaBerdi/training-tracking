package com.training.tracking.web;

import com.training.tracking.dto.StateDto;
import com.training.tracking.dto.StateRevisionDto;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.StateService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/state")
public class StateController {

    private final StateService stateService;

    public StateController(StateService stateService) {
        this.stateService = stateService;
    }

    @GetMapping
    public StateDto getState(@AuthenticationPrincipal UserPrincipal principal) {
        return stateService.getState(principal.id());
    }

    /** {@code 409} when {@code revision} is behind the stored one: someone saved in the meantime. */
    @PutMapping
    public StateRevisionDto putState(@AuthenticationPrincipal UserPrincipal principal,
                                     @Valid @RequestBody StateDto state) {
        return stateService.saveState(principal.id(), state);
    }
}
