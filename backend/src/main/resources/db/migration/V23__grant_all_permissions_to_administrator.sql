-- Astra-School — garantir à l'administrateur le catalogue complet des permissions.
-- Les migrations précédentes attribuaient toutes les permissions existantes à
-- l'administrateur lors de V3, mais les permissions créées ensuite n'étaient
-- pas automatiquement ajoutées à ce rôle.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
 CROSS JOIN app_permission p
 WHERE r.code = 'ADMINISTRATEUR'
ON CONFLICT DO NOTHING;
