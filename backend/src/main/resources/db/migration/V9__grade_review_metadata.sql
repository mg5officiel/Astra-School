-- Astra-School — métadonnées de revue pour les notes rejetées
-- Une note rejetée doit conserver l'identité et la date du réviseur.

ALTER TABLE student_grade
    DROP CONSTRAINT ck_grade_review_metadata;

ALTER TABLE student_grade
    ADD CONSTRAINT ck_grade_review_metadata CHECK (
        (status IN ('ENTERED', 'SUBMITTED')
            AND reviewed_by IS NULL AND reviewed_at IS NULL)
        OR
        (status IN ('VALIDATED', 'REJECTED')
            AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
    );
