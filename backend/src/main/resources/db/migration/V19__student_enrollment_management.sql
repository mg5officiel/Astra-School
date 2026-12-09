-- Astra-School — API de gestion des élèves, inscriptions et historique des transferts

CREATE SEQUENCE student_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE enrollment_class_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id) ON DELETE RESTRICT,
    from_class_id UUID NOT NULL REFERENCES school_class(id) ON DELETE RESTRICT,
    to_class_id UUID NOT NULL REFERENCES school_class(id) ON DELETE RESTRICT,
    reason TEXT NOT NULL CHECK (length(trim(reason)) > 0),
    changed_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_enrollment_class_history_different CHECK (from_class_id <> to_class_id)
);

CREATE INDEX ix_enrollment_class_history_enrollment
    ON enrollment_class_history(enrollment_id, changed_at);

-- Numéro technique lisible et généré côté serveur : il n'est jamais fourni par le client.
-- Le numéro reste unique grâce à la contrainte déjà présente sur student.student_number.
