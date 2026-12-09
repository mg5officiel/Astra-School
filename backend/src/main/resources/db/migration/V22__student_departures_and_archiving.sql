-- Astra-School — départs définitifs, transferts externes et archivage

ALTER TABLE enrollment DROP CONSTRAINT IF EXISTS enrollment_status_check;
ALTER TABLE enrollment DROP CONSTRAINT IF EXISTS ck_enrollment_status;
ALTER TABLE enrollment ADD CONSTRAINT ck_enrollment_status
    CHECK (status IN ('ACTIVE', 'CANCELLED', 'COMPLETED', 'TRANSFERRED', 'WITHDRAWN'));

CREATE TABLE student_lifecycle_event (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
    enrollment_id UUID REFERENCES enrollment(id) ON DELETE RESTRICT,
    event_type VARCHAR(30) NOT NULL
        CHECK (event_type IN ('EXTERNAL_TRANSFER', 'WITHDRAWAL', 'ARCHIVAL')),
    reason TEXT NOT NULL CHECK (length(trim(reason)) > 0),
    destination_school VARCHAR(180),
    effective_date DATE NOT NULL DEFAULT CURRENT_DATE,
    recorded_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_student_departure_destination
        CHECK (event_type <> 'EXTERNAL_TRANSFER'
               OR (destination_school IS NOT NULL AND length(trim(destination_school)) > 0))
);

CREATE INDEX ix_student_lifecycle_student_date
    ON student_lifecycle_event(student_id, effective_date DESC, recorded_at DESC);

-- L'archivage est terminal. Les statuts de départ ne peuvent pas être remis à ACTIVE
-- sans une procédure administrative explicite ultérieure.
CREATE OR REPLACE FUNCTION protect_terminal_student_status()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status IN ('TRANSFERRED', 'WITHDRAWN', 'ARCHIVED')
       AND NEW.status = 'ACTIVE' THEN
        RAISE EXCEPTION 'Un dossier ayant un statut de départ ne peut pas être réactivé directement'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'ARCHIVED' AND NEW.status <> 'ARCHIVED' THEN
        RAISE EXCEPTION 'Un dossier archivé ne peut pas être réactivé directement'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_terminal_student_status
    BEFORE UPDATE OF status ON student
    FOR EACH ROW EXECUTE FUNCTION protect_terminal_student_status();

INSERT INTO app_permission (code, label, module)
VALUES ('STUDENT_ARCHIVE', 'Archiver un dossier élève', 'STUDENTS')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission(role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r CROSS JOIN app_permission p
 WHERE r.code IN ('ADMINISTRATEUR', 'PROVISEUR')
   AND p.code = 'STUDENT_ARCHIVE'
ON CONFLICT DO NOTHING;
