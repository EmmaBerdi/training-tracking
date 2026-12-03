package com.training.tracking.domain;

import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class SessionValueId implements Serializable {

    private Long sessionId;
    private Long exerciseId;
    private String side;
    /** {@link SessionValue#KIND_WORK} or {@link SessionValue#KIND_WARMUP}; each kind numbers its sets from 0. */
    private String kind;
    private Integer setIndex;

    public SessionValueId() { }

    public SessionValueId(Long sessionId, Long exerciseId, String side, String kind,
                          Integer setIndex) {
        this.sessionId = sessionId;
        this.exerciseId = exerciseId;
        this.side = side;
        this.kind = kind;
        this.setIndex = setIndex;
    }

    public Long getSessionId() { return sessionId; }
    public void setSessionId(Long sessionId) { this.sessionId = sessionId; }

    public Long getExerciseId() { return exerciseId; }
    public void setExerciseId(Long exerciseId) { this.exerciseId = exerciseId; }

    public String getSide() { return side; }
    public void setSide(String side) { this.side = side; }

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public Integer getSetIndex() { return setIndex; }
    public void setSetIndex(Integer setIndex) { this.setIndex = setIndex; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SessionValueId that)) return false;
        return Objects.equals(sessionId, that.sessionId)
                && Objects.equals(exerciseId, that.exerciseId)
                && Objects.equals(side, that.side)
                && Objects.equals(kind, that.kind)
                && Objects.equals(setIndex, that.setIndex);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sessionId, exerciseId, side, kind, setIndex);
    }
}
