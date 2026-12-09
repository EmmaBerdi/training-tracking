--liquibase formatted sql

-- A weekly series can skip weeks: interval_weeks = 2 trains its weekdays every second week. Which
-- weeks count is fixed by week_anchor, the Monday of a week the series trains in. It is kept apart
-- from start_date because splitting a series moves the start of the new half to any date, and the
-- rhythm must not flip when that date lies in an off week. Existing rules train every week, so their
-- anchor is simply the week they started in.

--changeset emmaberdi:027-recurring-rule-interval-weeks splitStatements:true endDelimiter:; dbms:postgresql
--comment Week interval and its anchor week on recurring rules.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'recurring_rule' AND column_name = 'interval_weeks'

ALTER TABLE recurring_rule
    ADD COLUMN interval_weeks SMALLINT NOT NULL DEFAULT 1
        CONSTRAINT chk_recurring_rule_interval_weeks CHECK (interval_weeks BETWEEN 1 AND 52),
    ADD COLUMN week_anchor DATE;

UPDATE recurring_rule SET week_anchor = date_trunc('week', start_date)::date;

ALTER TABLE recurring_rule
    ALTER COLUMN week_anchor SET NOT NULL,
    ADD CONSTRAINT chk_recurring_rule_week_anchor_monday CHECK (extract(isodow FROM week_anchor) = 1),
    -- Only a rule that picks its dates by weekday has weeks to skip.
    ADD CONSTRAINT chk_recurring_rule_interval_weeks_need_weekly CHECK (interval_weeks = 1 OR pattern = 'weekly');

--rollback ALTER TABLE recurring_rule DROP COLUMN IF EXISTS week_anchor, DROP COLUMN IF EXISTS interval_weeks;
