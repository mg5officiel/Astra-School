-- Astra-School — gouvernance des années scolaires
-- Une année ouverte est nécessairement l'unique année active.

ALTER TABLE academic_year
    ADD CONSTRAINT ck_academic_year_active_status CHECK (
        (status = 'OPEN' AND is_active = TRUE)
        OR (status IN ('PLANNED', 'CLOSED') AND is_active = FALSE)
    );

INSERT INTO app_permission (code, label, module) VALUES
    ('ACADEMIC_YEAR_READ', 'Consulter les années scolaires', 'SCHOOL'),
    ('ACADEMIC_YEAR_MANAGE', 'Créer et gérer les années scolaires', 'SCHOOL')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'ADMINISTRATEUR'
  AND p.code IN ('ACADEMIC_YEAR_READ', 'ACADEMIC_YEAR_MANAGE')
ON CONFLICT DO NOTHING;

-- Le Proviseur est responsable de l'ouverture et de la clôture institutionnelle.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'PROVISEUR'
  AND p.code IN ('ACADEMIC_YEAR_READ', 'ACADEMIC_YEAR_MANAGE')
ON CONFLICT DO NOTHING;

-- Les autres fonctions consultent le calendrier annuel sans pouvoir le modifier.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code IN (
    'PROMOTEUR', 'CENSEUR', 'SURVEILLANT_GENERAL',
    'ECONOME', 'SECRETAIRE', 'ENSEIGNANT'
)
  AND p.code = 'ACADEMIC_YEAR_READ'
ON CONFLICT DO NOTHING;
