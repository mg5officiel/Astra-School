-- Astra-School — règles officielles par défaut et moyennes annuelles sur périodes disponibles
ALTER TABLE grading_policy
    ADD COLUMN classwork_weight NUMERIC(6,2) NOT NULL DEFAULT 1 CHECK (classwork_weight > 0),
    ADD COLUMN composition_weight NUMERIC(6,2) NOT NULL DEFAULT 2 CHECK (composition_weight > 0);

ALTER TABLE grading_policy ALTER COLUMN missing_grade_policy SET DEFAULT 'BLOCK_PUBLICATION';
UPDATE grading_policy SET missing_grade_policy = 'BLOCK_PUBLICATION';

-- Le paramétrage initial reprend l'article 6 de l'arrêté n°94-9439/MESSRS-CAB
-- publié au Journal officiel du Mali : moyenne de classe au poids 1,
-- composition au poids 2. Chaque année reçoit ces valeurs par défaut.
INSERT INTO grading_policy (academic_year_id)
SELECT id FROM academic_year
ON CONFLICT (academic_year_id) DO NOTHING;

CREATE OR REPLACE FUNCTION create_default_grading_policy()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO grading_policy (academic_year_id, classwork_weight, composition_weight)
    VALUES (NEW.id, 1, 2)
    ON CONFLICT (academic_year_id) DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_create_default_grading_policy
    AFTER INSERT ON academic_year
    FOR EACH ROW EXECUTE FUNCTION create_default_grading_policy();

-- Le Proviseur est responsable de l'établissement et peut configurer les règles
-- pédagogiques officielles pour son lycée.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
 CROSS JOIN app_permission p
 WHERE r.code = 'PROVISEUR'
   AND p.code = 'GRADING_POLICY_MANAGE'
ON CONFLICT DO NOTHING;

CREATE TABLE annual_report_card (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED'
        CHECK (status IN ('PUBLISHED', 'REVOKED')),
    grade_scale NUMERIC(6,2) NOT NULL CHECK (grade_scale > 0),
    general_average NUMERIC(8,4) NOT NULL CHECK (general_average >= 0),
    available_trimesters SMALLINT NOT NULL CHECK (available_trimesters BETWEEN 1 AND 3),
    header_snapshot JSONB NOT NULL,
    content_snapshot JSONB NOT NULL,
    published_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_annual_report_card_enrollment_year UNIQUE (enrollment_id, academic_year_id)
);

CREATE INDEX ix_annual_report_card_year_status
    ON annual_report_card (academic_year_id, status);

CREATE OR REPLACE FUNCTION validate_annual_report_card_publication()
RETURNS TRIGGER AS $$
DECLARE
    enrollment_year UUID;
    year_state VARCHAR(20);
    available_count INTEGER;
BEGIN
    SELECT academic_year_id INTO enrollment_year
      FROM enrollment WHERE id = NEW.enrollment_id;
    SELECT status INTO year_state
      FROM academic_year WHERE id = NEW.academic_year_id;

    IF enrollment_year IS NULL OR enrollment_year <> NEW.academic_year_id THEN
        RAISE EXCEPTION 'Le bulletin annuel et l''inscription doivent appartenir à la même année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF year_state <> 'CLOSED' THEN
        RAISE EXCEPTION 'Le bulletin annuel ne peut être publié qu''après clôture de l''année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT COUNT(*) INTO available_count
      FROM report_card rc
      JOIN school_period sp ON sp.id = rc.school_period_id
     WHERE rc.enrollment_id = NEW.enrollment_id
       AND rc.academic_year_id = NEW.academic_year_id
       AND rc.status = 'PUBLISHED'
       AND sp.period_type = 'TRIMESTER';

    IF available_count = 0 OR available_count > 3
       OR NEW.available_trimesters <> available_count THEN
        RAISE EXCEPTION 'Le bulletin annuel doit reprendre exactement les bulletins trimestriels publiés disponibles (1 à 3)'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_annual_report_card_publication
    BEFORE INSERT ON annual_report_card
    FOR EACH ROW EXECUTE FUNCTION validate_annual_report_card_publication();

CREATE OR REPLACE FUNCTION protect_published_annual_report_card()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status = 'PUBLISHED' THEN
        RAISE EXCEPTION 'Un bulletin annuel publié est immuable ; une procédure de révocation tracée est nécessaire'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_published_annual_report_card
    BEFORE UPDATE OR DELETE ON annual_report_card
    FOR EACH ROW EXECUTE FUNCTION protect_published_annual_report_card();
