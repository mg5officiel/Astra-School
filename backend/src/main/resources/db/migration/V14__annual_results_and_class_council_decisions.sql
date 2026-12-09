-- Astra-School — classements, appréciations et décisions du conseil de classe

CREATE TABLE annual_decision_policy (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    class_level_id UUID NOT NULL REFERENCES class_level(id) ON DELETE RESTRICT,
    pass_threshold NUMERIC(5,2) NOT NULL DEFAULT 10 CHECK (pass_threshold > 0 AND pass_threshold <= 20),
    repeat_minimum NUMERIC(5,2) NOT NULL DEFAULT 7 CHECK (repeat_minimum >= 0 AND repeat_minimum < pass_threshold),
    appreciation_very_good NUMERIC(5,2) NOT NULL DEFAULT 16,
    appreciation_good NUMERIC(5,2) NOT NULL DEFAULT 14,
    appreciation_fairly_good NUMERIC(5,2) NOT NULL DEFAULT 12,
    appreciation_passable NUMERIC(5,2) NOT NULL DEFAULT 10,
    appreciation_weak NUMERIC(5,2) NOT NULL DEFAULT 7,
    updated_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_annual_decision_policy_year_level UNIQUE (academic_year_id, class_level_id),
    CONSTRAINT ck_appreciation_thresholds CHECK (
        appreciation_very_good <= 20 AND appreciation_good < appreciation_very_good
        AND appreciation_fairly_good < appreciation_good
        AND appreciation_passable < appreciation_fairly_good
        AND appreciation_weak < appreciation_passable
        AND appreciation_weak >= 0
    )
);

INSERT INTO annual_decision_policy (academic_year_id, class_level_id)
SELECT ay.id, cl.id
  FROM academic_year ay
 CROSS JOIN class_level cl
ON CONFLICT (academic_year_id, class_level_id) DO NOTHING;

CREATE OR REPLACE FUNCTION create_default_annual_decision_policies()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO annual_decision_policy (academic_year_id, class_level_id)
    SELECT NEW.id, cl.id FROM class_level cl
    ON CONFLICT (academic_year_id, class_level_id) DO NOTHING;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_create_default_annual_decision_policies
    AFTER INSERT ON academic_year
    FOR EACH ROW EXECUTE FUNCTION create_default_annual_decision_policies();

CREATE TABLE annual_student_decision (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    annual_report_card_id UUID NOT NULL REFERENCES annual_report_card(id) ON DELETE RESTRICT,
    proposed_outcome VARCHAR(30) NOT NULL
        CHECK (proposed_outcome IN ('PASS', 'REPEAT', 'EXCLUSION_PROPOSED', 'PENDING_COUNCIL')),
    workflow_status VARCHAR(30) NOT NULL DEFAULT 'PROPOSED'
        CHECK (workflow_status IN ('PROPOSED', 'APPROVED', 'REJECTED', 'SUBMITTED_TO_AUTHORITY')),
    council_comment TEXT NOT NULL,
    decision_comment TEXT,
    proposed_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    proposed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    reviewed_at TIMESTAMPTZ,
    CONSTRAINT uq_annual_student_decision_enrollment UNIQUE (enrollment_id),
    CONSTRAINT ck_exclusion_not_school_approved CHECK (
        proposed_outcome <> 'EXCLUSION_PROPOSED' OR workflow_status <> 'APPROVED'
    ),
    CONSTRAINT ck_annual_decision_review_metadata CHECK (
        (workflow_status = 'PROPOSED' AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR (workflow_status <> 'PROPOSED' AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
    )
);

CREATE INDEX ix_annual_student_decision_status
    ON annual_student_decision (workflow_status, proposed_at DESC);

CREATE OR REPLACE FUNCTION validate_annual_student_decision()
RETURNS TRIGGER AS $$
DECLARE
    enrollment_year UUID;
    report_enrollment UUID;
    report_year UUID;
    year_status VARCHAR(20);
BEGIN
    SELECT academic_year_id INTO enrollment_year FROM enrollment WHERE id = NEW.enrollment_id;
    SELECT enrollment_id, academic_year_id INTO report_enrollment, report_year
      FROM annual_report_card WHERE id = NEW.annual_report_card_id AND status = 'PUBLISHED';
    SELECT status INTO year_status FROM academic_year WHERE id = enrollment_year;

    IF enrollment_year IS NULL OR report_enrollment IS NULL
       OR report_enrollment <> NEW.enrollment_id OR report_year <> enrollment_year THEN
        RAISE EXCEPTION 'La décision doit être liée au bulletin annuel publié de la même inscription'
            USING ERRCODE = 'check_violation';
    END IF;
    IF year_status <> 'CLOSED' THEN
        RAISE EXCEPTION 'Une décision annuelle ne peut être enregistrée que pour une année clôturée'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_annual_student_decision
    BEFORE INSERT OR UPDATE OF enrollment_id, annual_report_card_id
    ON annual_student_decision
    FOR EACH ROW EXECUTE FUNCTION validate_annual_student_decision();

CREATE OR REPLACE FUNCTION protect_annual_student_decision_history()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.workflow_status IN ('APPROVED', 'SUBMITTED_TO_AUTHORITY') THEN
        RAISE EXCEPTION 'Une décision approuvée ou transmise est verrouillée ; une procédure de rectification auditée est nécessaire'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_annual_student_decision_history
    BEFORE UPDATE OR DELETE ON annual_student_decision
    FOR EACH ROW EXECUTE FUNCTION protect_annual_student_decision_history();

INSERT INTO app_permission (code, label, module) VALUES
    ('ANNUAL_RESULT_READ', 'Consulter les classements et résultats annuels', 'GRADES'),
    ('ANNUAL_DECISION_PROPOSE', 'Préparer les propositions du conseil de classe', 'GRADES'),
    ('ANNUAL_DECISION_REVIEW', 'Valider ou transmettre les décisions annuelles', 'GRADES'),
    ('ANNUAL_DECISION_POLICY_MANAGE', 'Configurer les seuils et appréciations annuels', 'GRADES')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE (r.code IN ('ADMINISTRATEUR', 'PROVISEUR')
       AND p.code IN ('ANNUAL_RESULT_READ', 'ANNUAL_DECISION_PROPOSE',
                      'ANNUAL_DECISION_REVIEW', 'ANNUAL_DECISION_POLICY_MANAGE'))
   OR (r.code = 'CENSEUR'
       AND p.code IN ('ANNUAL_RESULT_READ', 'ANNUAL_DECISION_PROPOSE'))
   OR (r.code IN ('PROMOTEUR', 'SECRETAIRE')
       AND p.code = 'ANNUAL_RESULT_READ')
ON CONFLICT DO NOTHING;
