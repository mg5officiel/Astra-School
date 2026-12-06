-- Astra-School — durcissement des invariants pédagogiques
-- Les périodes ne se chevauchent pas et les affectations utilisées par des évaluations sont stables.

CREATE OR REPLACE FUNCTION validate_school_period()
RETURNS TRIGGER AS $$
DECLARE
    year_start DATE;
    year_end DATE;
BEGIN
    SELECT start_date, end_date
      INTO year_start, year_end
      FROM academic_year
     WHERE id = NEW.academic_year_id;

    IF year_start IS NULL OR NEW.start_date < year_start OR NEW.end_date > year_end THEN
        RAISE EXCEPTION 'La période doit être comprise dans les dates de son année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM school_period sp
         WHERE sp.academic_year_id = NEW.academic_year_id
           AND sp.id IS DISTINCT FROM NEW.id
           AND daterange(sp.start_date, sp.end_date, '[]')
               && daterange(NEW.start_date, NEW.end_date, '[]')
    ) THEN
        RAISE EXCEPTION 'Deux périodes d''une même année scolaire ne peuvent pas se chevaucher'
            USING ERRCODE = 'exclusion_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_school_period
    BEFORE INSERT OR UPDATE OF academic_year_id, start_date, end_date
    ON school_period
    FOR EACH ROW EXECUTE FUNCTION validate_school_period();

CREATE OR REPLACE FUNCTION protect_teacher_assignment_identity()
RETURNS TRIGGER AS $$
BEGIN
    IF (
        NEW.academic_year_id IS DISTINCT FROM OLD.academic_year_id
        OR NEW.school_class_id IS DISTINCT FROM OLD.school_class_id
        OR NEW.subject_id IS DISTINCT FROM OLD.subject_id
        OR NEW.teacher_user_id IS DISTINCT FROM OLD.teacher_user_id
    ) AND EXISTS (
        SELECT 1 FROM assessment a WHERE a.teacher_assignment_id = OLD.id
    ) THEN
        RAISE EXCEPTION 'Une affectation déjà utilisée par une évaluation ne peut pas être réaffectée ; désactivez-la et créez-en une nouvelle'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_teacher_assignment_identity
    BEFORE UPDATE OF academic_year_id, school_class_id, subject_id, teacher_user_id
    ON teacher_assignment
    FOR EACH ROW EXECUTE FUNCTION protect_teacher_assignment_identity();

CREATE OR REPLACE FUNCTION validate_assessment_period()
RETURNS TRIGGER AS $$
DECLARE
    assignment_year UUID;
    assignment_active BOOLEAN;
    period_year UUID;
    period_start DATE;
    period_end DATE;
    period_state VARCHAR(20);
    year_state VARCHAR(20);
BEGIN
    SELECT academic_year_id, is_active
      INTO assignment_year, assignment_active
      FROM teacher_assignment
     WHERE id = NEW.teacher_assignment_id;

    SELECT academic_year_id, start_date, end_date, status
      INTO period_year, period_start, period_end, period_state
      FROM school_period
     WHERE id = NEW.school_period_id;

    SELECT status INTO year_state
      FROM academic_year
     WHERE id = assignment_year;

    IF assignment_year IS NULL OR period_year IS NULL OR assignment_year <> period_year THEN
        RAISE EXCEPTION 'L''évaluation et l''affectation doivent appartenir à la même année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.assessment_date < period_start OR NEW.assessment_date > period_end THEN
        RAISE EXCEPTION 'La date de l''évaluation doit être comprise dans la période scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.status = 'OPEN'
       AND (assignment_active IS DISTINCT FROM TRUE
            OR period_state <> 'OPEN'
            OR year_state <> 'OPEN') THEN
        RAISE EXCEPTION 'Une évaluation ne peut être ouverte que si l''affectation, la période et l''année sont ouvertes'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION protect_assessment_identity()
RETURNS TRIGGER AS $$
BEGIN
    IF (
        NEW.teacher_assignment_id IS DISTINCT FROM OLD.teacher_assignment_id
        OR NEW.school_period_id IS DISTINCT FROM OLD.school_period_id
    ) AND EXISTS (
        SELECT 1 FROM student_grade g WHERE g.assessment_id = OLD.id
    ) THEN
        RAISE EXCEPTION 'Une évaluation comportant des notes ne peut pas changer de classe, matière, enseignant ou période'
            USING ERRCODE = 'check_violation';
    END IF;

    IF EXISTS (
        SELECT 1 FROM student_grade g
         WHERE g.assessment_id = OLD.id
           AND g.score > NEW.max_score
    ) THEN
        RAISE EXCEPTION 'Le nouveau barème est inférieur à une note déjà saisie'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_assessment_identity
    BEFORE UPDATE OF teacher_assignment_id, school_period_id, max_score
    ON assessment
    FOR EACH ROW EXECUTE FUNCTION protect_assessment_identity();

CREATE OR REPLACE FUNCTION validate_student_grade()
RETURNS TRIGGER AS $$
DECLARE
    assigned_class UUID;
    assigned_year UUID;
    assignment_active BOOLEAN;
    period_state VARCHAR(20);
    year_state VARCHAR(20);
    assessment_state VARCHAR(20);
    assessment_max NUMERIC(7,2);
BEGIN
    SELECT ta.school_class_id, ta.academic_year_id, ta.is_active,
           a.status, a.max_score, sp.status, ay.status
      INTO assigned_class, assigned_year, assignment_active,
           assessment_state, assessment_max, period_state, year_state
      FROM assessment a
      JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
      JOIN school_period sp ON sp.id = a.school_period_id
      JOIN academic_year ay ON ay.id = ta.academic_year_id
     WHERE a.id = NEW.assessment_id;

    IF assigned_class IS NULL THEN
        RAISE EXCEPTION 'Évaluation introuvable ou affectation invalide'
            USING ERRCODE = 'foreign_key_violation';
    END IF;
    IF assignment_active IS DISTINCT FROM TRUE THEN
        RAISE EXCEPTION 'L''affectation de l''enseignant n''est plus active'
            USING ERRCODE = 'check_violation';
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
