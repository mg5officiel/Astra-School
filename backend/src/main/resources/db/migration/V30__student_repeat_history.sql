-- Astra-School — historique des redoublements antérieurs et validation du dossier.
ALTER TABLE student
    ADD COLUMN repeat_history_reviewed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN repeat_history_review_note TEXT,
    ADD COLUMN repeat_history_reviewed_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    ADD COLUMN repeat_history_reviewed_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_student_repeat_history_review
    CHECK (
        (repeat_history_reviewed = FALSE
            AND repeat_history_reviewed_by IS NULL
            AND repeat_history_reviewed_at IS NULL)
        OR
        (repeat_history_reviewed = TRUE
            AND repeat_history_reviewed_by IS NOT NULL
            AND repeat_history_reviewed_at IS NOT NULL
            AND repeat_history_review_note IS NOT NULL)
    );

CREATE TABLE student_external_repeat_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES student(id) ON DELETE RESTRICT,
    class_level_id UUID NOT NULL REFERENCES class_level(id) ON DELETE RESTRICT,
    school_year_label VARCHAR(30) NOT NULL,
    previous_school VARCHAR(180) NOT NULL,
    notes TEXT,
    recorded_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    is_voided BOOLEAN NOT NULL DEFAULT FALSE,
    void_reason TEXT,
    voided_by UUID REFERENCES app_user(id) ON DELETE RESTRICT,
    voided_at TIMESTAMPTZ,
    CONSTRAINT ck_student_external_repeat_void_metadata CHECK (
        (is_voided = FALSE AND void_reason IS NULL AND voided_by IS NULL AND voided_at IS NULL)
        OR
        (is_voided = TRUE AND void_reason IS NOT NULL AND voided_by IS NOT NULL AND voided_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_student_external_repeat_active
    ON student_external_repeat_history(student_id, class_level_id, school_year_label)
    WHERE is_voided = FALSE;

CREATE INDEX ix_student_external_repeat_history_student
    ON student_external_repeat_history(student_id, recorded_at DESC);

INSERT INTO app_permission(code, label, module)
VALUES ('STUDENT_REPEAT_HISTORY_MANAGE', 'Gérer et vérifier l’historique des redoublements', 'STUDENTS')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission(role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
  CROSS JOIN app_permission p
 WHERE r.code IN ('SECRETAIRE', 'PROVISEUR', 'ADMINISTRATEUR')
   AND p.code = 'STUDENT_REPEAT_HISTORY_MANAGE'
ON CONFLICT DO NOTHING;
