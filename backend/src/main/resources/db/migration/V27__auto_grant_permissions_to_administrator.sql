-- Astra-School — attribuer automatiquement toute nouvelle permission à l'administrateur.
-- V23 répare le catalogue déjà présent ; ce déclencheur protège aussi les futures migrations.
CREATE OR REPLACE FUNCTION grant_new_permission_to_administrator()
RETURNS TRIGGER AS $$
BEGIN
    INSERT INTO role_permission (role_id, permission_id)
    SELECT r.id, NEW.id
      FROM app_role r
     WHERE r.code = 'ADMINISTRATEUR'
    ON CONFLICT DO NOTHING;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_grant_new_permission_to_administrator
    AFTER INSERT ON app_permission
    FOR EACH ROW
    EXECUTE FUNCTION grant_new_permission_to_administrator();
