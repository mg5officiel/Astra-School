-- Astra-School — présences, retards et suivi disciplinaire

CREATE TABLE attendance_record (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    attendance_date DATE NOT NULL,
    session VARCHAR(20) NOT NULL CHECK (session IN ('MORNING', 'AFTERNOON')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PRESENT', 'ABSENT', 'LATE')),
    late_minutes SMALLINT,
    is_justified BOOLEAN NOT NULL DEFAULT FALSE,
    justification TEXT,
    recorded_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_attendance_enrollment_date_session UNIQUE (enrollment_id, attendance_date, session),
    CONSTRAINT ck_attendance_lateness CHECK (
        (status = 'LATE' AND late_minutes IS NOT NULL AND late_minutes > 0)
        OR (status <> 'LATE' AND late_minutes IS NULL)
    ),
    CONSTRAINT ck_attendance_justification CHECK (
        (is_justified = FALSE)
        OR (status IN ('ABSENT', 'LATE') AND justification IS NOT NULL AND length(trim(justification)) > 0)
    )
);
CREATE INDEX ix_attendance_date_class ON attendance_record(attendance_date, session);
CREATE INDEX ix_attendance_enrollment_date ON attendance_record(enrollment_id, attendance_date DESC);

CREATE OR REPLACE FUNCTION validate_attendance_record()
RETURNS TRIGGER AS $$
DECLARE
    enrollment_year UUID;
    year_start DATE;
    year_end DATE;
    year_status VARCHAR(20);
BEGIN
    SELECT e.academic_year_id, ay.start_date, ay.end_date, ay.status
      INTO enrollment_year, year_start, year_end, year_status
      FROM enrollment e
      JOIN academic_year ay ON ay.id = e.academic_year_id
     WHERE e.id = NEW.enrollment_id AND e.status = 'ACTIVE';

    IF enrollment_year IS NULL THEN
        RAISE EXCEPTION 'La présence doit concerner une inscription active'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.attendance_date < year_start OR NEW.attendance_date > year_end THEN
        RAISE EXCEPTION 'La date de présence doit appartenir à l''année scolaire de l''inscription'
            USING ERRCODE = 'check_violation';
    END IF;
    IF year_status <> 'OPEN' THEN
        RAISE EXCEPTION 'La saisie des présences exige une année scolaire ouverte'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_attendance_record
    BEFORE INSERT OR UPDATE ON attendance_record
    FOR EACH ROW EXECUTE FUNCTION validate_attendance_record();

CREATE TABLE discipline_incident (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    incident_date DATE NOT NULL,
    incident_type VARCHAR(30) NOT NULL
        CHECK (incident_type IN ('OBSERVATION', 'WARNING', 'TEMPORARY_EXCLUSION', 'OTHER')),
    description TEXT NOT NULL CHECK (length(trim(description)) > 0),
    measure_taken TEXT,
    start_date DATE,
    end_date DATE,
    guardian_notified BOOLEAN NOT NULL DEFAULT FALSE,
    guardian_notification_note TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'RECORDED'
        CHECK (status IN ('RECORDED', 'REVIEWED', 'CANCELLED')),
    recorded_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    reviewed_at TIMESTAMPTZ,
    review_comment TEXT,
    CONSTRAINT ck_discipline_dates CHECK (
        (incident_type <> 'TEMPORARY_EXCLUSION' OR (start_date IS NOT NULL AND end_date IS NOT NULL))
        AND (start_date IS NULL OR end_date IS NULL OR end_date >= start_date)
    ),
    CONSTRAINT ck_discipline_review_metadata CHECK (
        (status = 'RECORDED' AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR (status IN ('REVIEWED', 'CANCELLED') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
    )
);
CREATE INDEX ix_discipline_incident_enrollment_date
    ON discipline_incident(enrollment_id, incident_date DESC);
CREATE INDEX ix_discipline_incident_status
    ON discipline_incident(status, incident_date DESC);

CREATE OR REPLACE FUNCTION validate_discipline_incident()
RETURNS TRIGGER AS $$
DECLARE
    year_start DATE;
    year_end DATE;
BEGIN
    SELECT ay.start_date, ay.end_date INTO year_start, year_end
      FROM enrollment e
      JOIN academic_year ay ON ay.id = e.academic_year_id
     WHERE e.id = NEW.enrollment_id;

    IF year_start IS NULL OR NEW.incident_date < year_start OR NEW.incident_date > year_end THEN
        RAISE EXCEPTION 'La date de l''incident doit appartenir à l''année scolaire de l''inscription'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.start_date IS NOT NULL AND (NEW.start_date < year_start OR NEW.start_date > year_end) THEN
        RAISE EXCEPTION 'La date de début de mesure doit appartenir à l''année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.end_date IS NOT NULL AND (NEW.end_date < year_start OR NEW.end_date > year_end) THEN
        RAISE EXCEPTION 'La date de fin de mesure doit appartenir à l''année scolaire'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_discipline_incident
    BEFORE INSERT OR UPDATE OF enrollment_id, incident_date, start_date, end_date
    ON discipline_incident
    FOR EACH ROW EXECUTE FUNCTION validate_discipline_incident();

CREATE OR REPLACE FUNCTION protect_discipline_incident_history()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status IN ('REVIEWED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Un incident examiné ou annulé est verrouillé ; une procédure de rectification auditée est nécessaire'
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Un incident disciplinaire ne peut pas être supprimé ; utilisez le statut CANCELLED'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_discipline_incident_history
    BEFORE UPDATE OR DELETE ON discipline_incident
    FOR EACH ROW EXECUTE FUNCTION protect_discipline_incident_history();

INSERT INTO app_permission (code, label, module) VALUES
    ('DISCIPLINE_READ', 'Consulter les incidents disciplinaires', 'ATTENDANCE'),
    ('DISCIPLINE_REVIEW', 'Examiner ou annuler un incident disciplinaire', 'ATTENDANCE')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE (r.code = 'ADMINISTRATEUR'
       AND p.code IN ('DISCIPLINE_READ', 'DISCIPLINE_REVIEW'))
   OR (r.code = 'PROVISEUR'
       AND p.code IN ('DISCIPLINE_READ', 'DISCIPLINE_REVIEW'))
   OR (r.code = 'CENSEUR'
       AND p.code IN ('ATTENDANCE_READ', 'DISCIPLINE_READ'))
   OR (r.code = 'SURVEILLANT_GENERAL'
       AND p.code IN ('ATTENDANCE_READ', 'ATTENDANCE_MANAGE',
                      'DISCIPLINE_MANAGE', 'DISCIPLINE_READ'))
   OR (r.code = 'ENSEIGNANT'
       AND p.code = 'ATTENDANCE_READ')
ON CONFLICT DO NOTHING;
