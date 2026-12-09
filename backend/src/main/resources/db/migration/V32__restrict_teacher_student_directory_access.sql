-- Astra-School — réduction du périmètre de consultation du rôle Enseignant
-- Les enseignants consultent les élèves et les notes à travers leurs affectations,
-- jamais via l'annuaire global ou la liste générale des inscriptions.

DELETE FROM role_permission rp
USING app_role r, app_permission p
WHERE rp.role_id = r.id
  AND rp.permission_id = p.id
  AND r.code = 'ENSEIGNANT'
  AND p.code IN ('STUDENT_READ', 'ENROLLMENT_READ');
