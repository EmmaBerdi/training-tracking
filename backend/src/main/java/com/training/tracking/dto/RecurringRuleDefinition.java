package com.training.tracking.dto;

import java.util.List;
import java.util.UUID;

/** What a series is, apart from where it starts — shared by creating one and redefining one. */
public interface RecurringRuleDefinition {

    UUID sessionTypeId();

    /** The pinned plan, for {@code planMode=fixed}. */
    String dayId();

    String time();

    String notes();

    /** 'weekly' with a weekday bitmask, or 'interval' with a day count. */
    String pattern();

    Integer weekdays();

    Integer intervalDays();

    /** 'weekly' only: every this many weeks; null means every week. */
    Integer intervalWeeks();

    String endDate();

    /** 'fixed' (the default), 'weekday' or 'rotation'. */
    String planMode();

    /** The plans for 'weekday' and 'rotation'; ignored by 'fixed'. */
    List<RulePlanEntry> plans();
}
