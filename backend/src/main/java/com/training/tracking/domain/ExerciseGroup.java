package com.training.tracking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** A superset or circuit within a block; its members name it by {@link #groupKey}. */
@Embeddable
public class ExerciseGroup {

    /** The client-generated id, unique within its block. */
    @Column(name = "group_key", nullable = false, length = 32)
    private String groupKey;

    /** The pause after each round; null runs no rest timer. */
    @Column(name = "rest_sec")
    private Short restSec;

    public ExerciseGroup() { }

    public ExerciseGroup(String groupKey, Short restSec) {
        this.groupKey = groupKey;
        this.restSec = restSec;
    }

    public String getGroupKey() { return groupKey; }
    public Short getRestSec() { return restSec; }
}
