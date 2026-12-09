package com.training.tracking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "block_kind")
public class BlockKind {

    /** The keys of the six defaults; mirrors the CHECK on {@code block_kind.kind_key}. */
    public static final List<String> DEFAULT_KEYS = List.of("huefte", "skill", "kraft", "explosiv", "core", "ausdauer");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_id", nullable = false, unique = true, updatable = false)
    private UUID externalId = UUID.randomUUID();

    /** Null means one of the seeded defaults, visible to everyone; otherwise a kind owned by this user. */
    @Column(name = "user_id")
    private Long userId;

    /** One of {@link #DEFAULT_KEYS} on a default, null on an account's own kind. */
    @Column(name = "kind_key", length = 32, updatable = false)
    private String kindKey;

    @Column(nullable = false, length = 64)
    private String label;

    /** {@code #rrggbb}. */
    @Column(nullable = false, length = 7)
    private String color;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Long getId() { return id; }

    public UUID getExternalId() { return externalId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getKindKey() { return kindKey; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
