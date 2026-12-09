package com.training.tracking.service;

import com.training.tracking.domain.BlockKind;
import com.training.tracking.dto.BlockDto;
import com.training.tracking.dto.BlockKindDto;
import com.training.tracking.dto.BlockKindRequest;
import com.training.tracking.repository.BlockKindRepository;
import com.training.tracking.repository.BlockRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Block kinds work like session types: the six defaults are everyone's and fixed, and every account
 * can add, rename, recolour and delete kinds of its own. Someone else's kind reads as not found.
 */
@Service
public class BlockKindService {

    /** Own kinds one account can keep; the six defaults don't count. */
    static final int MAX_PER_USER = 50;

    private final BlockKindRepository blockKindRepository;
    private final BlockRepository blockRepository;

    public BlockKindService(BlockKindRepository blockKindRepository, BlockRepository blockRepository) {
        this.blockKindRepository = blockKindRepository;
        this.blockRepository = blockRepository;
    }

    /** The kinds one account may put a block under, looked up by each of the ways a block names one. */
    public static final class Visible {

        private final Map<Long, BlockKind> byId = new LinkedHashMap<>();
        private final Map<UUID, BlockKind> byExternalId = new LinkedHashMap<>();
        private final Map<String, BlockKind> byKey = new LinkedHashMap<>();

        Visible(List<BlockKind> kinds) {
            for (BlockKind kind : kinds) {
                byId.put(kind.getId(), kind);
                byExternalId.put(kind.getExternalId(), kind);
                if (kind.getKindKey() != null) {
                    byKey.put(kind.getKindKey(), kind);
                }
            }
        }

        public BlockKind byId(Long id) {
            return byId.get(id);
        }

        /** The kind a submitted block names: by id, else by a default's key from an older client. */
        public BlockKind of(BlockDto block) {
            BlockKind kind = block.kindId() != null ? byExternalId.get(block.kindId())
                    : block.kind() != null ? byKey.get(block.kind()) : null;
            if (kind == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown block kind");
            }
            return kind;
        }
    }

    @Transactional(readOnly = true)
    public Visible visible(Long userId) {
        return new Visible(blockKindRepository.findAllByUserIdIsNullOrUserIdOrderByIdAsc(userId));
    }

    @Transactional(readOnly = true)
    public List<BlockKindDto> list(Long userId) {
        return blockKindRepository.findAllByUserIdIsNullOrUserIdOrderByIdAsc(userId).stream()
                .map(BlockKindService::toDto)
                .toList();
    }

    @Transactional
    public BlockKindDto create(Long userId, BlockKindRequest request) {
        if (blockKindRepository.countByUserId(userId) >= MAX_PER_USER) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "at most " + MAX_PER_USER + " own block kinds per user");
        }
        requireFreeLabel(userId, request.label().strip(), null);
        BlockKind kind = new BlockKind();
        kind.setUserId(userId);
        kind.setLabel(request.label().strip());
        kind.setColor(request.color().toLowerCase());
        kind.setCreatedAt(Instant.now());
        return toDto(blockKindRepository.save(kind));
    }

    @Transactional
    public BlockKindDto update(Long userId, UUID externalId, BlockKindRequest request) {
        BlockKind kind = own(userId, externalId);
        requireFreeLabel(userId, request.label().strip(), kind.getId());
        kind.setLabel(request.label().strip());
        kind.setColor(request.color().toLowerCase());
        return toDto(kind);
    }

    @Transactional
    public void delete(Long userId, UUID externalId) {
        BlockKind kind = own(userId, externalId);
        if (blockRepository.countByBlockKindId(kind.getId()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "block kind is still used by a block");
        }
        blockKindRepository.delete(kind);
    }

    /** A label already shown in the account's list, a default's included, would make the picker ambiguous. */
    private void requireFreeLabel(Long userId, String label, Long exceptId) {
        boolean taken = blockKindRepository.findAllByUserIdIsNullOrUserIdOrderByIdAsc(userId).stream()
                .anyMatch(k -> !k.getId().equals(exceptId) && k.getLabel().equalsIgnoreCase(label));
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "a block kind with this label already exists");
        }
    }

    /** A default can't be changed, and someone else's kind reads as not found, like one that doesn't exist. */
    private BlockKind own(Long userId, UUID externalId) {
        return blockKindRepository.findByExternalId(externalId)
                .filter(k -> userId.equals(k.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "block kind not found"));
    }

    private static BlockKindDto toDto(BlockKind kind) {
        return new BlockKindDto(kind.getExternalId(), kind.getKindKey(), kind.getLabel(), kind.getColor(),
                kind.getUserId() != null);
    }
}
