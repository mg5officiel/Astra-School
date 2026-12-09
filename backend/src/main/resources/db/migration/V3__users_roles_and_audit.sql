-- Astra-School — identité, rôles, permissions et audit

CREATE TABLE app_user (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(80) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(180),
    phone VARCHAR(40),
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    failed_login_attempts SMALLINT NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until TIMESTAMPTZ,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_app_user_email ON app_user (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE app_role (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(40) NOT NULL UNIQUE,
    label VARCHAR(100) NOT NULL,
    description TEXT,
    is_system BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE app_permission (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(80) NOT NULL UNIQUE,
    label VARCHAR(140) NOT NULL,
    module VARCHAR(50) NOT NULL,
    description TEXT
);

CREATE TABLE user_role (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES app_role(id) ON DELETE RESTRICT,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE role_permission (
    role_id UUID NOT NULL REFERENCES app_role(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES app_permission(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE refresh_token (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_refresh_token_expiry CHECK (expires_at > created_at)
);
CREATE INDEX ix_refresh_token_user_active ON refresh_token (user_id, expires_at)
    WHERE revoked_at IS NULL;

CREATE TABLE audit_log (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id VARCHAR(100),
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip_address INET,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_log_occurred_at ON audit_log (occurred_at DESC);
CREATE INDEX ix_audit_log_entity ON audit_log (entity_type, entity_id);

INSERT INTO app_role (code, label, description) VALUES
    ('ADMINISTRATEUR', 'Administrateur', 'Administration technique et fonctionnelle'),
    ('PROMOTEUR', 'Promoteur', 'Représentant du propriétaire de l’établissement'),
    ('PROVISEUR', 'Proviseur', 'Direction de l’établissement'),
    ('CENSEUR', 'Censeur', 'Coordination pédagogique'),
    ('SURVEILLANT_GENERAL', 'Surveillant général', 'Suivi de la vie scolaire'),
    ('ECONOME', 'Économe', 'Gestion financière et matérielle'),
    ('SECRETAIRE', 'Secrétaire', 'Gestion administrative des dossiers'),
    ('ENSEIGNANT', 'Enseignant', 'Saisie et consultation pédagogique');

INSERT INTO app_permission (code, label, module) VALUES
    ('DASHBOARD_VIEW', 'Consulter le tableau de bord', 'DASHBOARD'),
    ('ESTABLISHMENT_READ', 'Consulter les informations de l’établissement', 'SETTINGS'),
    ('ESTABLISHMENT_UPDATE', 'Modifier les informations de l’établissement', 'SETTINGS'),
    ('USER_READ', 'Consulter les utilisateurs', 'USERS'),
    ('USER_CREATE', 'Créer un utilisateur', 'USERS'),
    ('USER_UPDATE', 'Modifier un utilisateur', 'USERS'),
    ('USER_DISABLE', 'Désactiver un utilisateur', 'USERS'),
    ('ROLE_ASSIGN', 'Attribuer des rôles', 'USERS'),
    ('STUDENT_READ', 'Consulter les élèves', 'STUDENTS'),
    ('STUDENT_CREATE', 'Créer un élève', 'STUDENTS'),
    ('STUDENT_UPDATE', 'Modifier un élève', 'STUDENTS'),
    ('ENROLLMENT_MANAGE', 'Gérer les inscriptions', 'ENROLLMENTS'),
    ('CLASS_MANAGE', 'Gérer les classes et séries', 'SCHOOL'),
    ('ATTENDANCE_READ', 'Consulter les présences', 'ATTENDANCE'),
    ('ATTENDANCE_MANAGE', 'Gérer les présences', 'ATTENDANCE'),
    ('GRADE_READ', 'Consulter les notes', 'GRADES'),
    ('GRADE_MANAGE', 'Saisir et modifier les notes', 'GRADES'),
    ('REPORT_CARD_READ', 'Consulter les bulletins', 'REPORT_CARDS'),
    ('REPORT_CARD_PUBLISH', 'Valider et publier les bulletins', 'REPORT_CARDS'),
    ('FEE_CONFIGURE', 'Configurer les frais et tarifs', 'FINANCE'),
    ('PAYMENT_READ', 'Consulter les paiements', 'FINANCE'),
    ('PAYMENT_CREATE', 'Enregistrer un paiement', 'FINANCE'),
    ('PAYMENT_CANCEL', 'Annuler un paiement avec traçabilité', 'FINANCE'),
    ('REPORT_EXPORT', 'Exporter les états et rapports', 'REPORTS'),
    ('AUDIT_READ', 'Consulter le journal d’audit', 'SECURITY');

-- L'administrateur reçoit le catalogue complet. Les autres profils seront
-- associés à leurs permissions après validation de la matrice avec le lycée.
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
  FROM app_role r
 CROSS JOIN app_permission p
 WHERE r.code = 'ADMINISTRATEUR';
