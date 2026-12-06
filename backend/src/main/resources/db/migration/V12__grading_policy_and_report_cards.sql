-- Astra-School — paramétrage du calcul et archivage des bulletins
CREATE TABLE grading_policy (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL UNIQUE REFERENCES academic_year(id) ON DELETE RESTRICT,
    grade_scale NUMERIC(6,2) NOT NULL DEFAULT 20 CHECK (grade_scale > 0),
    rounding_scale SMALLINT NOT NULL DEFAULT 2 CHECK (rounding_scale BETWEEN 0 AND 4),
    rounding_mode VARCHAR(20) NOT NULL DEFAULT 'HALF_UP'
        CHECK (rounding_mode IN ('HALF_UP', 'HALF_EVEN', 'DOWN')),
    missing_grade_policy VARCHAR(20) NOT NULL DEFAULT 'EXCLUDE'
        CHECK (missing_grade_policy IN ('EXCLUDE', 'BLOCK_PUBLICATION')),
    minimum_subject_count SMALLINT NOT NULL DEFAULT 1 CHECK (minimum_subject_count > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE report_card (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    school_period_id UUID NOT NULL REFERENCES school_period(id) ON DELETE RESTRICT,
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED'
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'REVOKED')),
    grade_scale NUMERIC(6,2) NOT NULL CHECK (grade_scale > 0),
    general_average NUMERIC(8,4) NOT NULL CHECK (general_average >= 0),
    header_snapshot JSONB NOT NULL,
    content_snapshot JSONB NOT NULL,
    published_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_report_card_enrollment_period UNIQUE (enrollment_id, school_period_id)
);
CREATE INDEX ix_report_card_period ON report_card (school_period_id, academic_year_id, status);

CREATE OR REPLACE FUNCTION validate_report_card_publication()
RETURNS TRIGGER AS $$
DECLARE
    enrollment_year UUID;
    period_year UUID;
    period_state VARCHAR(20);
BEGIN
    SELECT academic_year_id INTO enrollment_year
      FROM enrollment WHERE id = NEW.enrollment_id;
    SELECT academic_year_id, status INTO period_year, period_state
      FROM school_period WHERE id = NEW.school_period_id;

    IF enrollment_year IS NULL OR period_year IS NULL OR enrollment_year <> period_year
       OR NEW.academic_year_id <> enrollment_year THEN
        RAISE EXCEPTION 'Le bulletin, l''inscription et la période doivent appartenir à la même année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF period_state <> 'CLOSED' THEN
        RAISE EXCEPTION 'Un bulletin ne peut être publié que lorsque la période est clôturée'
            USING ERRCODE = 'check_violation';
    END IF;
    IF EXISTS (
        SELECT 1
          FROM student_grade g
          JOIN assessment a ON a.id = g.assessment_id
         WHERE g.enrollment_id = NEW.enrollment_id
           AND a.school_period_id = NEW.school_period_id
           AND g.status <> 'VALIDATED'
    ) THEN
        RAISE EXCEPTION 'Toutes les notes saisies de la période doivent être validées avant publication'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_report_card_publication
    BEFORE INSERT ON report_card
    FOR EACH ROW EXECUTE FUNCTION validate_report_card_publication();

CREATE OR REPLACE FUNCTION protect_published_report_card()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status = 'PUBLISHED' THEN
        RAISE EXCEPTION 'Un bulletin publié est immuable ; une procédure de révocation tracée est nécessaire'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_published_report_card
    BEFORE UPDATE OR DELETE ON report_card
    FOR EACH ROW EXECUTE FUNCTION protect_published_report_card();

INSERT INTO app_permission (code, label, module) VALUES
    ('GRADING_POLICY_READ', 'Consulter les règles de calcul des moyennes', 'GRADES'),
    ('GRADING_POLICY_MANAGE', 'Configurer les règles de calcul des moyennes', 'GRADES')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code IN ('ADMINISTRATEUR', 'CENSEUR')
  AND p.code IN ('GRADING_POLICY_READ', 'GRADING_POLICY_MANAGE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code IN ('PROVISEUR', 'SECRETAIRE', 'ENSEIGNANT')
  AND p.code = 'GRADING_POLICY_READ'
ON CONFLICT DO NOTHING;
