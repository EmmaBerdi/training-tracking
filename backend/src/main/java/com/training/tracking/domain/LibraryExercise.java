package com.training.tracking.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** An exercise to copy into a plan; never referenced by one. See changeset 018. */
@Entity
@Table(name = "library_exercise")
public class LibraryExercise {

    public static final String VISIBILITY_PRIVATE = "private";
    /** Seen by every user of the instance, not only its owner. */
    public static final String VISIBILITY_SHARED = "shared";

    /** Created by a user. */
    public static final String SOURCE_USER = "user";
    /** Imported from the free-exercise-db snapshot; see LibraryImporter. */
    public static final String SOURCE_FREE_EXERCISE_DB = "free-exercise-db";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_id", nullable = false, unique = true, updatable = false)
    private UUID externalId = UUID.randomUUID();

    /** Null means a built-in entry, visible to everyone; otherwise an entry owned by this user. */
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 16)
    private String visibility = VISIBILITY_PRIVATE;

    @Column(nullable = false, length = 32)
    private String source = SOURCE_USER;

    /** The entry's id in its source dataset; null for a user's own. */
    @Column(name = "source_ref", length = 128)
    private String sourceRef;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 16)
    private String type;

    @Column(nullable = false)
    private boolean uni;

    @Column(name = "block_kind", length = 32)
    private String blockKind;

    private Integer sets;

    @Column(length = 64)
    private String reps;

    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * The setup photos, in display order: the owner's own (changeset 020), or a built-in entry's
     * library photos (021). Batched so a search doesn't query once per entry.
     */
    @ElementCollection
    @CollectionTable(name = "library_exercise_image", joinColumns = @JoinColumn(name = "library_exercise_id"))
    @OrderColumn(name = "position")
    @Column(name = "image_id", nullable = false)
    @BatchSize(size = 100)
    private List<UUID> imageIds = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() { return id; }

    public UUID getExternalId() { return externalId; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getVisibility() { return visibility; }
    public void setVisibility(String visibility) { this.visibility = visibility; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public String getSourceRef() { return sourceRef; }
    public void setSourceRef(String sourceRef) { this.sourceRef = sourceRef; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public boolean isUni() { return uni; }
    public void setUni(boolean uni) { this.uni = uni; }

    public String getBlockKind() { return blockKind; }
    public void setBlockKind(String blockKind) { this.blockKind = blockKind; }

    public Integer getSets() { return sets; }
    public void setSets(Integer sets) { this.sets = sets; }

    public String getReps() { return reps; }
    public void setReps(String reps) { this.reps = reps; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public List<UUID> getImageIds() { return imageIds; }
    public void setImageIds(List<UUID> imageIds) { this.imageIds = imageIds; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
