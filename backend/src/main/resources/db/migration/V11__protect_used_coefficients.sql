-- Astra-School — protection des coefficients pédagogiques
-- Un coefficient ayant déjà servi à calculer des résultats ne peut plus être modifié.

CREATE OR REPLACE FUNCTION protect_class_subject_coefficient()
RETURNS TRIGGER AS $$
DECLARE
    year_state VARCHAR(20);
BEGIN
    SELECT status INTO year_state
      FROM academic_year
     WHERE id = OLD.academic_year_id
     FOR UPDATE;

    IF year_state = 'CLOSED' THEN
        RAISE EXCEPTION 'Les coefficients d''une année scolaire clôturée sont immuables'
            USING ERRCODE = 'check_violation';
    END IF;

    IF (
        NEW.academic_year_id IS DISTINCT FROM OLD.academic_year_id
        OR NEW.school_class_id IS DISTINCT FROM OLD.school_class_id
        OR NEW.subject_id IS DISTINCT FROM OLD.subject_id
        OR NEW.coefficient IS DISTINCT FROM OLD.coefficient
        OR NEW.is_active IS DISTINCT FROM OLD.is_active
    ) AND EXISTS (
        SELECT 1
          FROM teacher_assignment ta
          JOIN assessment a ON a.teacher_assignment_id = ta.id
          JOIN student_grade g ON g.assessment_id = a.id
         WHERE ta.academic_year_id = OLD.academic_year_id
           AND ta.school_class_id = OLD.school_class_id
           AND ta.subject_id = OLD.subject_id
    ) THEN
        RAISE EXCEPTION 'Ce coefficient est déjà utilisé par des notes ; il ne peut plus être modifié'
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_class_subject_coefficient
    BEFORE UPDATE ON class_subject_coefficient
    FOR EACH ROW EXECUTE FUNCTION protect_class_subject_coefficient();
