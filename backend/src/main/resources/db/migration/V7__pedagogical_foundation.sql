-- Astra-School — fondations pédagogiques annuelles
-- Les notes et évaluations sont toujours rattachées à une classe, une matière et une année.

CREATE TABLE school_period (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    code VARCHAR(30) NOT NULL,
    label VARCHAR(100) NOT NULL,
    period_type VARCHAR(20) NOT NULL
        CHECK (period_type IN ('TRIMESTER', 'SEMESTER', 'CUSTOM')),
    sequence_number SMALLINT NOT NULL CHECK (sequence_number > 0),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PLANNED'
        CHECK (status IN ('PLANNED', 'OPEN', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_school_period_code UNIQUE (academic_year_id, code),
    CONSTRAINT uq_school_period_sequence UNIQUE (academic_year_id, sequence_number),
    CONSTRAINT ck_school_period_dates CHECK (end_date >= start_date)
);
CREATE INDEX ix_school_period_year_status ON school_period (academic_year_id, status);

CREATE TABLE teacher_assignment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    school_class_id UUID NOT NULL REFERENCES school_class(id) ON DELETE RESTRICT,
    subject_id UUID NOT NULL REFERENCES subject(id) ON DELETE RESTRICT,
    teacher_user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    weekly_hours NUMERIC(4,1) CHECK (weekly_hours IS NULL OR weekly_hours > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_teacher_assignment_active
    ON teacher_assignment (academic_year_id, school_class_id, subject_id, teacher_user_id)
    WHERE is_active = TRUE;
CREATE INDEX ix_teacher_assignment_teacher
    ON teacher_assignment (teacher_user_id, academic_year_id, is_active);
CREATE INDEX ix_teacher_assignment_class
    ON teacher_assignment (school_class_id, subject_id, is_active);

CREATE TABLE class_subject_coefficient (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    school_class_id UUID NOT NULL REFERENCES school_class(id) ON DELETE RESTRICT,
    subject_id UUID NOT NULL REFERENCES subject(id) ON DELETE RESTRICT,
    coefficient NUMERIC(6,2) NOT NULL CHECK (coefficient > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_class_subject_coefficient UNIQUE (academic_year_id, school_class_id, subject_id)
);
CREATE INDEX ix_class_subject_coefficient_class
    ON class_subject_coefficient (school_class_id, is_active);

-- Un enseignant ne peut être affecté qu'à une classe de la même année,
-- et le compte doit porter le rôle ENSEIGNANT.
CREATE OR REPLACE FUNCTION validate_teacher_assignment()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM school_class sc
        WHERE sc.id = NEW.school_class_id
          AND sc.academic_year_id = NEW.academic_year_id
    ) THEN
        RAISE EXCEPTION 'La classe ne correspond pas à l''année de l''affectation'
            USING ERRCODE = 'check_violation';
    END IF;

    IF NOT EXISTS (
        SELECT 1
          FROM user_role ur
          JOIN app_role ar ON ar.id = ur.role_id
         WHERE ur.user_id = NEW.teacher_user_id
           AND ar.code = 'ENSEIGNANT'
    ) THEN
        RAISE EXCEPTION 'Le compte affecté doit posséder le rôle ENSEIGNANT'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_teacher_assignment
    BEFORE INSERT OR UPDATE OF academic_year_id, school_class_id, teacher_user_id
    ON teacher_assignment
    FOR EACH ROW EXECUTE FUNCTION validate_teacher_assignment();

CREATE OR REPLACE FUNCTION validate_class_subject_coefficient()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM school_class sc
        WHERE sc.id = NEW.school_class_id
          AND sc.academic_year_id = NEW.academic_year_id
    ) THEN
        RAISE EXCEPTION 'La classe ne correspond pas à l''année du coefficient'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_class_subject_coefficient
    BEFORE INSERT OR UPDATE OF academic_year_id, school_class_id
    ON class_subject_coefficient
    FOR EACH ROW EXECUTE FUNCTION validate_class_subject_coefficient();

CREATE TABLE assessment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_assignment_id UUID NOT NULL REFERENCES teacher_assignment(id) ON DELETE RESTRICT,
    school_period_id UUID NOT NULL REFERENCES school_period(id) ON DELETE RESTRICT,
    title VARCHAR(180) NOT NULL,
    assessment_type VARCHAR(30) NOT NULL
        CHECK (assessment_type IN ('INTERROGATION', 'DEVOIR', 'COMPOSITION', 'EXAMEN_BLANC', 'AUTRE')),
    assessment_date DATE NOT NULL,
    max_score NUMERIC(7,2) NOT NULL CHECK (max_score > 0),
    coefficient NUMERIC(6,2) NOT NULL DEFAULT 1 CHECK (coefficient > 0),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED', 'VALIDATED')),
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_assessment_assignment_period
    ON assessment (teacher_assignment_id, school_period_id, assessment_date);
CREATE INDEX ix_assessment_status_date ON assessment (status, assessment_date);

CREATE OR REPLACE FUNCTION validate_assessment_period()
RETURNS TRIGGER AS $$
DECLARE
    assignment_year UUID;
    period_year UUID;
    period_start DATE;
    period_end DATE;
BEGIN
    SELECT academic_year_id INTO assignment_year
      FROM teacher_assignment WHERE id = NEW.teacher_assignment_id;
    SELECT academic_year_id, start_date, end_date
      INTO period_year, period_start, period_end
      FROM school_period WHERE id = NEW.school_period_id;

    IF assignment_year IS NULL OR period_year IS NULL OR assignment_year <> period_year THEN
        RAISE EXCEPTION 'L''évaluation et l''affectation doivent appartenir à la même année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.assessment_date < period_start OR NEW.assessment_date > period_end THEN
        RAISE EXCEPTION 'La date de l''évaluation doit être comprise dans la période scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_assessment_period
    BEFORE INSERT OR UPDATE OF teacher_assignment_id, school_period_id, assessment_date
    ON assessment
    FOR EACH ROW EXECUTE FUNCTION validate_assessment_period();

CREATE TABLE student_grade (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id UUID NOT NULL REFERENCES assessment(id) ON DELETE RESTRICT,
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    score NUMERIC(7,2) NOT NULL CHECK (score >= 0),
    status VARCHAR(20) NOT NULL DEFAULT 'ENTERED'
        CHECK (status IN ('ENTERED', 'SUBMITTED', 'VALIDATED', 'REJECTED')),
    comment TEXT,
    entered_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    entered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    reviewed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_student_grade_assessment_enrollment UNIQUE (assessment_id, enrollment_id),
    CONSTRAINT ck_grade_review_metadata CHECK (
        (status <> 'VALIDATED' AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR (status = 'VALIDATED' AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
    )
);
CREATE INDEX ix_student_grade_enrollment ON student_grade (enrollment_id, status);
CREATE INDEX ix_student_grade_assessment ON student_grade (assessment_id, status);

-- Empêche la saisie d'une note pour un élève hors de la classe de l'évaluation,
-- ou dans une année/période différente. Les notes sont verrouillées à la clôture.
CREATE OR REPLACE FUNCTION validate_student_grade()
RETURNS TRIGGER AS $$
DECLARE
    assigned_class UUID;
    assigned_year UUID;
    period_state VARCHAR(20);
    year_state VARCHAR(20);
    assessment_state VARCHAR(20);
    assessment_max NUMERIC(7,2);
BEGIN
    SELECT ta.school_class_id, ta.academic_year_id, a.status, a.max_score,
           sp.status, ay.status
      INTO assigned_class, assigned_year, assessment_state, assessment_max,
           period_state, year_state
      FROM assessment a
      JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
      JOIN school_period sp ON sp.id = a.school_period_id
      JOIN academic_year ay ON ay.id = ta.academic_year_id
     WHERE a.id = NEW.assessment_id;

    IF assigned_class IS NULL THEN
        RAISE EXCEPTION 'Évaluation introuvable ou affectation invalide'
            USING ERRCODE = 'foreign_key_violation';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM enrollment e
        WHERE e.id = NEW.enrollment_id
          AND e.school_class_id = assigned_class
          AND e.academic_year_id = assigned_year
          AND e.status = 'ACTIVE'
    ) THEN
        RAISE EXCEPTION 'L''élève doit être inscrit dans la classe de l''évaluation pour la même année'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.score > assessment_max THEN
        RAISE EXCEPTION 'La note ne peut pas dépasser le barème de l''évaluation'
            USING ERRCODE = 'check_violation';
    END IF;
    IF assessment_state <> 'OPEN' OR period_state <> 'OPEN' OR year_state <> 'OPEN' THEN
        RAISE EXCEPTION 'La saisie est impossible : évaluation, période ou année scolaire non ouverte'
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.status = 'VALIDATED' THEN
        RAISE EXCEPTION 'Une note validée ne peut pas être modifiée directement'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_student_grade
    BEFORE INSERT OR UPDATE
    ON student_grade
    FOR EACH ROW EXECUTE FUNCTION validate_student_grade();

-- Permissions du socle pédagogique. La Secrétaire et les enseignants saisissent ;
-- le Censeur contrôle. Les filtres par classe/matière restent obligatoires côté API.
INSERT INTO app_permission (code, label, module) VALUES
    ('ACADEMIC_PERIOD_READ', 'Consulter les périodes scolaires', 'SCHOOL'),
    ('ACADEMIC_PERIOD_MANAGE', 'Gérer les périodes scolaires', 'SCHOOL'),
    ('TEACHER_ASSIGNMENT_READ', 'Consulter les affectations pédagogiques', 'SCHOOL'),
    ('TEACHER_ASSIGNMENT_MANAGE', 'Gérer les affectations des enseignants', 'SCHOOL'),
    ('SUBJECT_COEFFICIENT_READ', 'Consulter les coefficients des matières', 'GRADES'),
    ('SUBJECT_COEFFICIENT_MANAGE', 'Gérer les coefficients des matières', 'GRADES'),
    ('ASSESSMENT_READ', 'Consulter les évaluations', 'GRADES'),
    ('ASSESSMENT_MANAGE', 'Créer et organiser les évaluations', 'GRADES')
ON CONFLICT (code) DO NOTHING;

-- L'administrateur conserve l'intégralité des permissions, y compris celles ajoutées après V3.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
 CROSS JOIN app_permission p
 WHERE r.code = 'ADMINISTRATEUR'
   AND p.code IN (
       'ACADEMIC_PERIOD_READ', 'ACADEMIC_PERIOD_MANAGE',
       'TEACHER_ASSIGNMENT_READ', 'TEACHER_ASSIGNMENT_MANAGE',
       'SUBJECT_COEFFICIENT_READ', 'SUBJECT_COEFFICIENT_MANAGE',
       'ASSESSMENT_READ', 'ASSESSMENT_MANAGE'
   )
ON CONFLICT DO NOTHING;

-- Proviseur : consultation et supervision.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'PROVISEUR'
  AND p.code IN ('ACADEMIC_PERIOD_READ', 'TEACHER_ASSIGNMENT_READ', 'ASSESSMENT_READ')
ON CONFLICT DO NOTHING;

-- Censeur : configuration pédagogique et contrôle des résultats.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'CENSEUR'
  AND p.code IN (
      'ACADEMIC_PERIOD_READ', 'ACADEMIC_PERIOD_MANAGE',
      'TEACHER_ASSIGNMENT_READ', 'TEACHER_ASSIGNMENT_MANAGE',
      'SUBJECT_COEFFICIENT_READ', 'SUBJECT_COEFFICIENT_MANAGE',
      'ASSESSMENT_READ', 'ASSESSMENT_MANAGE'
  )
ON CONFLICT DO NOTHING;

-- Secrétaire : consultation des évaluations et saisie des notes, sans validation.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'SECRETAIRE'
  AND p.code IN (
      'ACADEMIC_PERIOD_READ', 'ASSESSMENT_READ',
      'SUBJECT_COEFFICIENT_READ', 'GRADE_ENTRY'
  )
ON CONFLICT DO NOTHING;

-- Enseignant : consultation et saisie dans ses classes/matières affectées.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'ENSEIGNANT'
  AND p.code IN (
      'ACADEMIC_PERIOD_READ', 'TEACHER_ASSIGNMENT_READ',
      'SUBJECT_COEFFICIENT_READ', 'ASSESSMENT_READ', 'GRADE_ENTRY'
  )
ON CONFLICT DO NOTHING;
