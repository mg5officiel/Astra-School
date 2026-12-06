-- Catalogue pédagogique : lecture des matières et gestion réservée à l'équipe de direction pédagogique.
INSERT INTO app_permission (code, label, module) VALUES
    ('SUBJECT_CATALOG_READ', 'Consulter le catalogue des matières', 'SCHOOL'),
    ('SUBJECT_CATALOG_MANAGE', 'Gérer le catalogue des matières', 'SCHOOL')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r CROSS JOIN app_permission p
 WHERE r.code = 'ADMINISTRATEUR'
   AND p.code IN ('SUBJECT_CATALOG_READ', 'SUBJECT_CATALOG_MANAGE')
ON CONFLICT DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r CROSS JOIN app_permission p
 WHERE r.code = 'PROVISEUR'
   AND p.code = 'SUBJECT_CATALOG_READ'
ON CONFLICT DO NOTHING;

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r CROSS JOIN app_permission p
 WHERE r.code = 'CENSEUR'
   AND p.code IN ('SUBJECT_CATALOG_READ', 'SUBJECT_CATALOG_MANAGE')
ON CONFLICT DO NOTHING;
