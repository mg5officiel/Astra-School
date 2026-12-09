-- Astra-School — organisation des compositions et examens blancs

CREATE TABLE exam_session (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id UUID NOT NULL UNIQUE REFERENCES assessment(id) ON DELETE RESTRICT,
    room_id UUID NOT NULL REFERENCES timetable_room(id) ON DELETE RESTRICT,
    exam_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'COMPLETED', 'CANCELLED')),
    instructions TEXT,
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    published_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ,
    completed_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    completed_at TIMESTAMPTZ,
    cancelled_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    cancelled_at TIMESTAMPTZ,
    cancellation_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_exam_session_time CHECK (end_time > start_time),
    CONSTRAINT ck_exam_session_publication CHECK (
        status NOT IN ('PUBLISHED', 'COMPLETED') OR
        (published_by IS NOT NULL AND published_at IS NOT NULL)
    ),
    CONSTRAINT ck_exam_session_completion CHECK (
        status <> 'COMPLETED' OR (completed_by IS NOT NULL AND completed_at IS NOT NULL)
    ),
    CONSTRAINT ck_exam_session_cancellation CHECK (
        status <> 'CANCELLED' OR
        (cancelled_by IS NOT NULL AND cancelled_at IS NOT NULL
         AND cancellation_reason IS NOT NULL AND length(trim(cancellation_reason)) > 0)
    )
);

CREATE INDEX ix_exam_session_date_status ON exam_session(exam_date, status);

CREATE TABLE exam_session_supervisor (
    exam_session_id UUID NOT NULL REFERENCES exam_session(id) ON DELETE RESTRICT,
    supervisor_user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    assigned_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (exam_session_id, supervisor_user_id)
);
CREATE INDEX ix_exam_supervisor_user ON exam_session_supervisor(supervisor_user_id, exam_session_id);

CREATE TABLE exam_candidate (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    exam_session_id UUID NOT NULL REFERENCES exam_session(id) ON DELETE RESTRICT,
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    attendance_status VARCHAR(20) NOT NULL DEFAULT 'REGISTERED'
        CHECK (attendance_status IN ('REGISTERED', 'PRESENT', 'ABSENT', 'LATE', 'EXCUSED')),
    attendance_note TEXT,
    marked_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    marked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_exam_candidate UNIQUE (exam_session_id, enrollment_id),
    CONSTRAINT ck_exam_candidate_mark_metadata CHECK (
        (attendance_status = 'REGISTERED' AND marked_by IS NULL AND marked_at IS NULL)
        OR (attendance_status <> 'REGISTERED' AND marked_by IS NOT NULL AND marked_at IS NOT NULL)
    ),
    CONSTRAINT ck_exam_candidate_note CHECK (
        attendance_status NOT IN ('ABSENT', 'LATE', 'EXCUSED')
        OR attendance_note IS NOT NULL AND length(trim(attendance_note)) > 0
        OR attendance_status IN ('ABSENT', 'LATE')
    )
);
CREATE INDEX ix_exam_candidate_session_status ON exam_candidate(exam_session_id, attendance_status);

CREATE OR REPLACE FUNCTION validate_exam_session()
RETURNS TRIGGER AS $$
DECLARE
    assessment_year UUID;
    assessment_class UUID;
    assessment_type VARCHAR(30);
    assessment_date_value DATE;
    period_state VARCHAR(20);
    year_state VARCHAR(20);
    room_active BOOLEAN;
    candidate_count BIGINT;
    room_capacity SMALLINT;
    lock_keys TEXT[];
    lock_key TEXT;
BEGIN
    IF NEW.status = 'CANCELLED' THEN
        RETURN NEW;
    END IF;

    SELECT ta.academic_year_id, ta.school_class_id, a.assessment_type,
           a.assessment_date, sp.status, ay.status
      INTO assessment_year, assessment_class, assessment_type,
           assessment_date_value, period_state, year_state
      FROM assessment a
      JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
      JOIN school_period sp ON sp.id = a.school_period_id
      JOIN academic_year ay ON ay.id = ta.academic_year_id
     WHERE a.id = NEW.assessment_id;

    IF assessment_year IS NULL THEN
        RAISE EXCEPTION 'Évaluation introuvable'
            USING ERRCODE = 'foreign_key_violation';
    END IF;
    IF assessment_type NOT IN ('COMPOSITION', 'EXAMEN_BLANC') THEN
        RAISE EXCEPTION 'Seules les compositions et les examens blancs peuvent être planifiés ici'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.exam_date <> assessment_date_value THEN
        RAISE EXCEPTION 'La date de la séance doit correspondre à la date de l''évaluation'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.exam_date < (SELECT start_date FROM academic_year WHERE id = assessment_year)
       OR NEW.exam_date > (SELECT end_date FROM academic_year WHERE id = assessment_year) THEN
        RAISE EXCEPTION 'La date de l''épreuve doit appartenir à l''année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF year_state <> 'OPEN' OR period_state <> 'OPEN' THEN
        RAISE EXCEPTION 'La planification exige une année et une période scolaires ouvertes'
            USING ERRCODE = 'check_violation';
    END IF;
    SELECT is_active, capacity INTO room_active, room_capacity
      FROM timetable_room WHERE id = NEW.room_id;
    IF room_active IS DISTINCT FROM TRUE THEN
        RAISE EXCEPTION 'La salle est inactive ou introuvable'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT count(*) INTO candidate_count
      FROM enrollment e
     WHERE e.school_class_id = assessment_class
       AND e.academic_year_id = assessment_year
       AND e.status = 'ACTIVE';
    IF room_capacity IS NOT NULL AND candidate_count > room_capacity THEN
        RAISE EXCEPTION 'La capacité de la salle est inférieure au nombre de candidats'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT array_agg(k ORDER BY k) INTO lock_keys
      FROM unnest(ARRAY[
          'exam-class:' || assessment_class::text,
          'exam-room:' || NEW.room_id::text
      ]) AS keys(k);
    FOREACH lock_key IN ARRAY lock_keys LOOP
        PERFORM pg_advisory_xact_lock(hashtextextended(lock_key, 0));
    END LOOP;

    IF NEW.status IN ('DRAFT', 'PUBLISHED') AND EXISTS (
        SELECT 1
          FROM exam_session es
          JOIN assessment other_a ON other_a.id = es.assessment_id
          JOIN teacher_assignment other_ta ON other_ta.id = other_a.teacher_assignment_id
         WHERE es.id <> COALESCE(NEW.id, '00000000-0000-0000-0000-000000000000'::uuid)
           AND es.status IN ('DRAFT', 'PUBLISHED')
           AND es.exam_date = NEW.exam_date
           AND NEW.start_time < es.end_time
           AND NEW.end_time > es.start_time
           AND (other_ta.school_class_id = assessment_class OR es.room_id = NEW.room_id)
    ) THEN
        RAISE EXCEPTION 'Conflit de composition : classe ou salle déjà occupée sur ce créneau'
            USING ERRCODE = 'exclusion_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_exam_session
    BEFORE INSERT OR UPDATE OF assessment_id, room_id, exam_date, start_time, end_time, status
    ON exam_session
    FOR EACH ROW EXECUTE FUNCTION validate_exam_session();

CREATE OR REPLACE FUNCTION protect_exam_session_history()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Une séance d''examen ne peut pas être supprimée ; annulez-la avec un motif'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status IN ('COMPLETED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Une séance terminée ou annulée est verrouillée'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'PUBLISHED' AND (
        NEW.assessment_id IS DISTINCT FROM OLD.assessment_id
        OR NEW.room_id IS DISTINCT FROM OLD.room_id
        OR NEW.exam_date IS DISTINCT FROM OLD.exam_date
        OR NEW.start_time IS DISTINCT FROM OLD.start_time
        OR NEW.end_time IS DISTINCT FROM OLD.end_time
        OR NEW.created_by IS DISTINCT FROM OLD.created_by
    ) THEN
        RAISE EXCEPTION 'Une séance publiée ne peut pas être modifiée ; annulez-la puis recréez-la'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'PUBLISHED' AND NEW.status NOT IN ('PUBLISHED', 'COMPLETED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Transition de statut invalide pour une séance publiée'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_exam_session_history
    BEFORE UPDATE OR DELETE ON exam_session
    FOR EACH ROW EXECUTE FUNCTION protect_exam_session_history();

CREATE OR REPLACE FUNCTION validate_exam_supervisor()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM app_user u
          JOIN user_role ur ON ur.user_id = u.id
          JOIN app_role r ON r.id = ur.role_id
         WHERE u.id = NEW.supervisor_user_id
           AND u.is_enabled = TRUE
           AND r.code IN ('ENSEIGNANT', 'SURVEILLANT_GENERAL')
    ) THEN
        RAISE EXCEPTION 'Le surveillant doit être un enseignant ou un surveillant général actif'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_exam_supervisor
    BEFORE INSERT OR UPDATE ON exam_session_supervisor
    FOR EACH ROW EXECUTE FUNCTION validate_exam_supervisor();

CREATE OR REPLACE FUNCTION validate_exam_candidate()
RETURNS TRIGGER AS $$
DECLARE
    session_status VARCHAR(20);
    session_date DATE;
    candidate_class UUID;
    candidate_year UUID;
    expected_class UUID;
    expected_year UUID;
BEGIN
    SELECT es.status, es.exam_date, ta.school_class_id, ta.academic_year_id
      INTO session_status, session_date, expected_class, expected_year
      FROM exam_session es
      JOIN assessment a ON a.id = es.assessment_id
      JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
     WHERE es.id = NEW.exam_session_id;
    SELECT e.school_class_id, e.academic_year_id
      INTO candidate_class, candidate_year
      FROM enrollment e WHERE e.id = NEW.enrollment_id AND e.status = 'ACTIVE';

    IF session_status IS NULL OR candidate_class IS NULL
       OR candidate_class <> expected_class OR candidate_year <> expected_year THEN
        RAISE EXCEPTION 'Le candidat doit être inscrit dans la classe et l''année de cette épreuve'
            USING ERRCODE = 'check_violation';
    END IF;
    IF session_status NOT IN ('PUBLISHED', 'COMPLETED') AND NEW.attendance_status <> 'REGISTERED' THEN
        RAISE EXCEPTION 'L''émargement est disponible après publication de l''épreuve'
            USING ERRCODE = 'check_violation';
    END IF;
    IF session_status = 'COMPLETED' AND NEW.attendance_status IS DISTINCT FROM OLD.attendance_status THEN
        RAISE EXCEPTION 'L''émargement est verrouillé après clôture de l''épreuve'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_exam_candidate
    BEFORE INSERT OR UPDATE ON exam_candidate
    FOR EACH ROW EXECUTE FUNCTION validate_exam_candidate();

CREATE OR REPLACE FUNCTION protect_exam_candidate_history()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'La liste des candidats est conservée pour la traçabilité'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_exam_candidate_history
    BEFORE DELETE ON exam_candidate
    FOR EACH ROW EXECUTE FUNCTION protect_exam_candidate_history();

INSERT INTO app_permission (code, label, module) VALUES
    ('EXAM_READ', 'Consulter le calendrier et les listes d''examens', 'EXAMS'),
    ('EXAM_ATTENDANCE_MANAGE', 'Gérer l''émargement des examens', 'EXAMS')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE (r.code = 'ADMINISTRATEUR' AND p.code IN ('EXAM_READ', 'EXAM_MANAGE', 'EXAM_ATTENDANCE_MANAGE'))
   OR (r.code = 'PROVISEUR' AND p.code = 'EXAM_READ')
   OR (r.code = 'CENSEUR' AND p.code IN ('EXAM_READ', 'EXAM_MANAGE', 'EXAM_ATTENDANCE_MANAGE'))
   OR (r.code = 'SURVEILLANT_GENERAL' AND p.code IN ('EXAM_READ', 'EXAM_ATTENDANCE_MANAGE'))
   OR (r.code = 'SECRETAIRE' AND p.code = 'EXAM_READ')
   OR (r.code = 'ENSEIGNANT' AND p.code = 'EXAM_READ')
ON CONFLICT DO NOTHING;
