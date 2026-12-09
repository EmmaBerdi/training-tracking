package com.training.tracking.web;

import com.training.tracking.dto.BlockKindDto;
import com.training.tracking.dto.BlockKindRequest;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.BlockKindService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/block-kinds")
public class BlockKindController {

    private final BlockKindService blockKindService;

    public BlockKindController(BlockKindService blockKindService) {
        this.blockKindService = blockKindService;
    }

    @GetMapping
    public List<BlockKindDto> list(@AuthenticationPrincipal UserPrincipal principal) {
        return blockKindService.list(principal.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BlockKindDto create(@AuthenticationPrincipal UserPrincipal principal,
                               @Valid @RequestBody BlockKindRequest request) {
        return blockKindService.create(principal.id(), request);
    }

    /** Only an own kind; a default answers {@code 404} like someone else's. */
    @PutMapping("/{id}")
    public BlockKindDto update(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id,
                               @Valid @RequestBody BlockKindRequest request) {
        return blockKindService.update(principal.id(), id, request);
    }

    /** {@code 409} while a block still uses it. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        blockKindService.delete(principal.id(), id);
        return ResponseEntity.noContent().build();
    }
}
