-- Astra-School — permissions métier et matrice initiale des rôles
-- Les permissions sont atomiques ; les contrôles de périmètre (classe, année, matière)
-- doivent également être appliqués par les services métier.

INSERT INTO app_permission (code, label, module) VALUES
    ('FINANCE_OVERVIEW', 'Consulter les indicateurs financiers globaux', 'FINANCE'),
    ('EXPENSE_READ', 'Consulter les dépenses', 'FINANCE'),
    ('EXPENSE_MANAGE', 'Saisir et gérer les dépenses', 'FINANCE'),
    ('EXPENSE_APPROVE', 'Valider les dépenses', 'FINANCE'),
    ('PAYROLL_READ', 'Consulter la paie du personnel', 'PAYROLL'),
    ('PAYROLL_MANAGE', 'Gérer la paie du personnel', 'PAYROLL'),
    ('PAYMENT_REMINDER_MANAGE', 'Gérer les relances de paiement', 'FINANCE'),
    ('SCHEDULE_MANAGE', 'Gérer les emplois du temps', 'SCHOOL'),
    ('EXAM_MANAGE', 'Organiser les compositions et examens blancs', 'EXAMS'),
    ('GRADE_ENTRY', 'Saisir les notes', 'GRADES'),
    ('GRADE_REVIEW', 'Contrôler et valider les notes', 'GRADES'),
    ('DISCIPLINE_MANAGE', 'Gérer les incidents et mesures disciplinaires', 'ATTENDANCE'),
    ('CERTIFICATE_ISSUE', 'Éditer les certificats et attestations', 'ADMINISTRATION'),
    ('CORRESPONDENCE_MANAGE', 'Gérer la correspondance administrative', 'ADMINISTRATION'),
    ('ENROLLMENT_READ', 'Consulter les inscriptions', 'ENROLLMENTS'),
    ('REPORTS_READ', 'Consulter les états et rapports', 'REPORTS')
ON CONFLICT (code) DO NOTHING;

-- Promoteur : vision stratégique et financière en lecture seule.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'PROMOTEUR'
  AND p.code IN (
    'DASHBOARD_VIEW', 'ESTABLISHMENT_READ', 'STUDENT_READ', 'ENROLLMENT_READ',
    'FINANCE_OVERVIEW', 'PAYMENT_READ', 'EXPENSE_READ', 'PAYROLL_READ',
    'REPORTS_READ', 'REPORT_EXPORT'
  )
ON CONFLICT DO NOTHING;

-- Proviseur : supervision générale et validations institutionnelles.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'PROVISEUR'
  AND p.code IN (
    'DASHBOARD_VIEW', 'ESTABLISHMENT_READ', 'STUDENT_READ', 'ENROLLMENT_READ',
    'ENROLLMENT_MANAGE', 'CLASS_MANAGE', 'ATTENDANCE_READ', 'GRADE_READ',
    'GRADE_REVIEW', 'REPORT_CARD_READ', 'REPORT_CARD_PUBLISH',
    'FINANCE_OVERVIEW', 'PAYMENT_READ', 'EXPENSE_READ', 'EXPENSE_APPROVE',
    'PAYROLL_READ', 'REPORTS_READ', 'REPORT_EXPORT', 'USER_READ'
  )
ON CONFLICT DO NOTHING;

-- Censeur : pilotage de l'organisation pédagogique et validation des résultats.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'CENSEUR'
  AND p.code IN (
    'DASHBOARD_VIEW', 'STUDENT_READ', 'ENROLLMENT_READ', 'CLASS_MANAGE',
    'SCHEDULE_MANAGE', 'EXAM_MANAGE', 'GRADE_READ', 'GRADE_ENTRY',
    'GRADE_MANAGE', 'GRADE_REVIEW', 'REPORT_CARD_READ', 'REPORT_CARD_PUBLISH',
    'ATTENDANCE_READ', 'REPORTS_READ'
  )
ON CONFLICT DO NOTHING;

-- Surveillant général : présence, retards et discipline.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'SURVEILLANT_GENERAL'
  AND p.code IN (
    'DASHBOARD_VIEW', 'STUDENT_READ', 'ENROLLMENT_READ',
    'ATTENDANCE_READ', 'ATTENDANCE_MANAGE', 'DISCIPLINE_MANAGE'
  )
ON CONFLICT DO NOTHING;

-- Économe : opérations financières, caisse, dépenses et paie.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'ECONOME'
  AND p.code IN (
    'DASHBOARD_VIEW', 'STUDENT_READ', 'ENROLLMENT_READ',
    'FEE_CONFIGURE', 'PAYMENT_READ', 'PAYMENT_CREATE', 'PAYMENT_CANCEL',
    'PAYMENT_REMINDER_MANAGE', 'EXPENSE_READ', 'EXPENSE_MANAGE',
    'PAYROLL_READ', 'PAYROLL_MANAGE', 'REPORTS_READ', 'REPORT_EXPORT'
  )
ON CONFLICT DO NOTHING;

-- Secrétaire : accueil, dossiers, inscriptions, documents et saisie des notes.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'SECRETAIRE'
  AND p.code IN (
    'DASHBOARD_VIEW', 'ESTABLISHMENT_READ', 'STUDENT_READ', 'STUDENT_CREATE',
    'STUDENT_UPDATE', 'ENROLLMENT_READ', 'ENROLLMENT_MANAGE',
    'GRADE_READ', 'GRADE_ENTRY', 'REPORT_CARD_READ',
    'CERTIFICATE_ISSUE', 'CORRESPONDENCE_MANAGE'
  )
ON CONFLICT DO NOTHING;

-- Enseignant : droits de saisie pédagogique ; le périmètre réel sera limité
-- aux classes et matières qui lui sont affectées dans les services métier.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM app_role r CROSS JOIN app_permission p
WHERE r.code = 'ENSEIGNANT'
  AND p.code IN (
    'DASHBOARD_VIEW', 'STUDENT_READ', 'ENROLLMENT_READ',
    'GRADE_READ', 'GRADE_ENTRY', 'REPORT_CARD_READ'
  )
ON CONFLICT DO NOTHING;
