-- Le Proviseur est responsable de la configuration institutionnelle de l'établissement.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
  CROSS JOIN app_permission p
 WHERE r.code = 'PROVISEUR'
   AND p.code = 'ESTABLISHMENT_UPDATE'
ON CONFLICT DO NOTHING;
