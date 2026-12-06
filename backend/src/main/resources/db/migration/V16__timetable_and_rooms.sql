-- Astra-School — salles et emplois du temps hebdomadaires

CREATE TABLE timetable_room (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    capacity SMALLINT CHECK (capacity IS NULL OR capacity > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE timetable_entry (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    teacher_assignment_id UUID NOT NULL REFERENCES teacher_assignment(id) ON DELETE RESTRICT,
    academic_year_id UUID NOT NULL REFERENCES academic_year(id) ON DELETE RESTRICT,
    school_class_id UUID NOT NULL REFERENCES school_class(id) ON DELETE RESTRICT,
    room_id UUID REFERENCES timetable_room(id) ON DELETE RESTRICT,
    weekday SMALLINT NOT NULL CHECK (weekday BETWEEN 1 AND 6),
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED')),
    created_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    published_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ,
    cancelled_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    cancelled_at TIMESTAMPTZ,
    cancellation_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_timetable_time_range CHECK (end_time > start_time),
    CONSTRAINT ck_timetable_publication_metadata CHECK (
        (status <> 'PUBLISHED' OR (published_by IS NOT NULL AND published_at IS NOT NULL))
    ),
    CONSTRAINT ck_timetable_cancellation_metadata CHECK (
        (status <> 'CANCELLED' OR
         (cancelled_by IS NOT NULL AND cancelled_at IS NOT NULL
          AND cancellation_reason IS NOT NULL AND length(trim(cancellation_reason)) > 0))
    )
);
CREATE INDEX ix_timetable_class_weekday
    ON timetable_entry(academic_year_id, school_class_id, weekday, start_time)
    WHERE status IN ('DRAFT', 'PUBLISHED');
CREATE INDEX ix_timetable_assignment_weekday
    ON timetable_entry(teacher_assignment_id, weekday, start_time)
    WHERE status IN ('DRAFT', 'PUBLISHED');
CREATE INDEX ix_timetable_room_weekday
    ON timetable_entry(room_id, weekday, start_time)
    WHERE room_id IS NOT NULL AND status IN ('DRAFT', 'PUBLISHED');

CREATE OR REPLACE FUNCTION validate_timetable_entry()
RETURNS TRIGGER AS $$
DECLARE
    assignment_year UUID;
    assignment_class UUID;
    assignment_teacher UUID;
    year_state VARCHAR(20);
    lock_key TEXT;
    lock_keys TEXT[];
BEGIN
    -- Une annulation doit rester possible même si l'affectation a été désactivée
    -- ou si l'année a été clôturée depuis la publication du planning.
    IF NEW.status = 'CANCELLED' THEN
        RETURN NEW;
    END IF;

    SELECT ta.academic_year_id, ta.school_class_id, ta.teacher_user_id, ay.status
      INTO assignment_year, assignment_class, assignment_teacher, year_state
      FROM teacher_assignment ta
      JOIN academic_year ay ON ay.id = ta.academic_year_id
     WHERE ta.id = NEW.teacher_assignment_id AND ta.is_active = TRUE;

    IF assignment_year IS NULL THEN
        RAISE EXCEPTION 'Une affectation pédagogique active est obligatoire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.academic_year_id <> assignment_year OR NEW.school_class_id <> assignment_class THEN
        RAISE EXCEPTION 'La classe et l''année doivent correspondre à l''affectation pédagogique'
            USING ERRCODE = 'check_violation';
    END IF;
    IF year_state = 'CLOSED' THEN
        RAISE EXCEPTION 'Impossible de modifier un emploi du temps dans une année clôturée'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.end_time <= NEW.start_time THEN
        RAISE EXCEPTION 'L''heure de fin doit être postérieure à l''heure de début'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.room_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM timetable_room WHERE id = NEW.room_id AND is_active = TRUE
    ) THEN
        RAISE EXCEPTION 'La salle sélectionnée est inactive ou inexistante'
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status IN ('DRAFT', 'PUBLISHED') THEN
        SELECT array_agg(k ORDER BY k) INTO lock_keys
          FROM unnest(ARRAY[
              'class:' || NEW.school_class_id::text,
              'teacher:' || assignment_teacher::text,
              CASE WHEN NEW.room_id IS NULL THEN NULL ELSE 'room:' || NEW.room_id::text END
          ]) AS keys(k)
         WHERE k IS NOT NULL;
        FOREACH lock_key IN ARRAY lock_keys LOOP
            PERFORM pg_advisory_xact_lock(hashtextextended(lock_key, 0));
        END LOOP;

        IF EXISTS (
            SELECT 1 FROM timetable_entry te
            JOIN teacher_assignment other_ta ON other_ta.id = te.teacher_assignment_id
            WHERE te.id <> COALESCE(NEW.id, '00000000-0000-0000-0000-000000000000'::uuid)
              AND te.status IN ('DRAFT', 'PUBLISHED')
              AND te.weekday = NEW.weekday
              AND NEW.start_time < te.end_time
              AND NEW.end_time > te.start_time
              AND (
                  te.school_class_id = NEW.school_class_id
                  OR other_ta.teacher_user_id = assignment_teacher
                  OR (NEW.room_id IS NOT NULL AND te.room_id = NEW.room_id)
              )
        ) THEN
            RAISE EXCEPTION 'Conflit d''emploi du temps : classe, enseignant ou salle déjà occupé(e)'
                USING ERRCODE = 'exclusion_violation';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_timetable_entry
    BEFORE INSERT OR UPDATE OF teacher_assignment_id, academic_year_id, school_class_id,
        room_id, weekday, start_time, end_time, status
    ON timetable_entry
    FOR EACH ROW EXECUTE FUNCTION validate_timetable_entry();

CREATE OR REPLACE FUNCTION protect_timetable_entry_history()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Une séance planifiée ne peut pas être supprimée ; annulez-la avec un motif'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'CANCELLED' THEN
        RAISE EXCEPTION 'Une séance annulée est verrouillée'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'PUBLISHED' AND (
        NEW.teacher_assignment_id IS DISTINCT FROM OLD.teacher_assignment_id
        OR NEW.academic_year_id IS DISTINCT FROM OLD.academic_year_id
        OR NEW.school_class_id IS DISTINCT FROM OLD.school_class_id
        OR NEW.room_id IS DISTINCT FROM OLD.room_id
        OR NEW.weekday IS DISTINCT FROM OLD.weekday
        OR NEW.start_time IS DISTINCT FROM OLD.start_time
        OR NEW.end_time IS DISTINCT FROM OLD.end_time
        OR NEW.created_by IS DISTINCT FROM OLD.created_by
    ) THEN
        RAISE EXCEPTION 'Une séance publiée ne peut pas être modifiée ; annulez-la puis créez une nouvelle séance'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'PUBLISHED' AND NEW.status NOT IN ('PUBLISHED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Transition de statut invalide pour une séance publiée'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_timetable_entry_history
    BEFORE UPDATE OR DELETE ON timetable_entry
    FOR EACH ROW EXECUTE FUNCTION protect_timetable_entry_history();

INSERT INTO app_permission (code, label, module) VALUES
    ('SCHEDULE_READ', 'Consulter les emplois du temps', 'SCHOOL')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE (r.code = 'ADMINISTRATEUR' AND p.code IN ('SCHEDULE_READ', 'SCHEDULE_MANAGE'))
   OR (r.code = 'PROVISEUR' AND p.code = 'SCHEDULE_READ')
   OR (r.code = 'CENSEUR' AND p.code IN ('SCHEDULE_READ', 'SCHEDULE_MANAGE'))
   OR (r.code = 'SURVEILLANT_GENERAL' AND p.code = 'SCHEDULE_READ')
   OR (r.code = 'SECRETAIRE' AND p.code = 'SCHEDULE_READ')
   OR (r.code = 'ENSEIGNANT' AND p.code = 'SCHEDULE_READ')
ON CONFLICT DO NOTHING;
