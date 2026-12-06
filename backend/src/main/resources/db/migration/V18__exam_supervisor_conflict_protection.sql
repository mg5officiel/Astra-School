-- Astra-School — prévention des doubles affectations de surveillants d'examen

CREATE OR REPLACE FUNCTION validate_exam_supervisor_schedule()
RETURNS TRIGGER AS $$
DECLARE
    session_date DATE;
    session_start TIME;
    session_end TIME;
    session_state VARCHAR(20);
BEGIN
    SELECT exam_date, start_time, end_time, status
      INTO session_date, session_start, session_end, session_state
      FROM exam_session
     WHERE id = NEW.exam_session_id;

    IF session_state IS NULL THEN
        RAISE EXCEPTION 'Séance d''examen introuvable'
            USING ERRCODE = 'foreign_key_violation';
    END IF;

    IF session_state IN ('DRAFT', 'PUBLISHED') THEN
        PERFORM pg_advisory_xact_lock(
            hashtextextended('exam-supervisor:' || NEW.supervisor_user_id::text, 0)
        );

        IF EXISTS (
            SELECT 1
              FROM exam_session_supervisor other_ess
              JOIN exam_session other_es ON other_es.id = other_ess.exam_session_id
             WHERE other_ess.supervisor_user_id = NEW.supervisor_user_id
               AND other_ess.exam_session_id <> NEW.exam_session_id
               AND other_es.status IN ('DRAFT', 'PUBLISHED')
               AND other_es.exam_date = session_date
               AND session_start < other_es.end_time
               AND session_end > other_es.start_time
        ) THEN
            RAISE EXCEPTION 'Ce surveillant est déjà affecté à une autre épreuve sur ce créneau'
                USING ERRCODE = 'exclusion_violation';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_exam_supervisor_schedule
    BEFORE INSERT OR UPDATE OF exam_session_id, supervisor_user_id
    ON exam_session_supervisor
    FOR EACH ROW EXECUTE FUNCTION validate_exam_supervisor_schedule();
