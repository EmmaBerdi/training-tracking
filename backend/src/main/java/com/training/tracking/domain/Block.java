package com.training.tracking.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "block")
public class Block {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "day_id", nullable = false)
    private Day day;

    /**
     * The {@link BlockKind}, by id rather than as an association like {@link Day#getSessionTypeId()}:
     * kinds outlive the delete-and-recreate of {@code PUT /api/state}.
     */
    @Column(name = "block_kind_id", nullable = false)
    private Long blockKindId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int position;

    /** Its supersets and circuits; batched like {@link Exercise#getSteps()}. */
    @ElementCollection
    @CollectionTable(name = "exercise_group", joinColumns = @JoinColumn(name = "block_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 100)
    private List<ExerciseGroup> groups = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public Day getDay() { return day; }
    public void setDay(Day day) { this.day = day; }

    public Long getBlockKindId() { return blockKindId; }
    public void setBlockKindId(Long blockKindId) { this.blockKindId = blockKindId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }

    public List<ExerciseGroup> getGroups() { return groups; }
    public void setGroups(List<ExerciseGroup> groups) { this.groups = groups; }
}
