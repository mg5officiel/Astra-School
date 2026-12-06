-- Astra-School — limites configurables de redoublement et prévention du triplement.
-- Valeurs initiales : au plus deux redoublements sur le parcours et un seul par niveau.
ALTER TABLE annual_decision_policy
    ADD COLUMN max_total_repeats SMALLINT NOT NULL DEFAULT 2
        CHECK (max_total_repeats BETWEEN 0 AND 10),
    ADD COLUMN max_repeats_same_level SMALLINT NOT NULL DEFAULT 1
        CHECK (max_repeats_same_level BETWEEN 0 AND 10);

ALTER TABLE annual_decision_policy
    ADD CONSTRAINT ck_annual_repeat_limits
    CHECK (max_repeats_same_level <= max_total_repeats);
