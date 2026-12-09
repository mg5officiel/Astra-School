-- Astra-School — durcissement des écritures financières
-- Les erreurs métier remontent comme violations de contraintes PostgreSQL.
CREATE OR REPLACE FUNCTION validate_payment_allocation()
RETURNS TRIGGER AS $$
DECLARE
    payment_total NUMERIC(14, 2);
    payment_enrollment UUID;
    payment_allocated NUMERIC(14, 2);
    charge_total NUMERIC(14, 2);
    charge_enrollment UUID;
    charge_allocated NUMERIC(14, 2);
BEGIN
    SELECT amount, enrollment_id INTO payment_total, payment_enrollment
      FROM payment WHERE id = NEW.payment_id AND status = 'CONFIRMED'
      FOR UPDATE;
    IF payment_total IS NULL THEN
        RAISE EXCEPTION 'Le paiement doit être confirmé avant affectation'
            USING ERRCODE = 'check_violation';
    END IF;

    SELECT amount_due, enrollment_id INTO charge_total, charge_enrollment
      FROM student_charge WHERE id = NEW.student_charge_id
      FOR UPDATE;
    IF charge_total IS NULL THEN
        RAISE EXCEPTION 'La charge scolaire est introuvable'
            USING ERRCODE = 'check_violation';
    END IF;

    IF payment_enrollment <> charge_enrollment THEN
        RAISE EXCEPTION 'Un paiement ne peut être affecté qu''aux charges de la même inscription'
            USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        SELECT COALESCE(SUM(amount_allocated), 0) INTO payment_allocated
          FROM payment_allocation
         WHERE payment_id = NEW.payment_id
           AND NOT (payment_id = OLD.payment_id AND student_charge_id = OLD.student_charge_id);
        SELECT COALESCE(SUM(amount_allocated), 0) INTO charge_allocated
          FROM payment_allocation
         WHERE student_charge_id = NEW.student_charge_id
           AND NOT (payment_id = OLD.payment_id AND student_charge_id = OLD.student_charge_id);
    ELSE
        SELECT COALESCE(SUM(amount_allocated), 0) INTO payment_allocated
          FROM payment_allocation WHERE payment_id = NEW.payment_id;
        SELECT COALESCE(SUM(amount_allocated), 0) INTO charge_allocated
          FROM payment_allocation WHERE student_charge_id = NEW.student_charge_id;
    END IF;

    IF payment_allocated + NEW.amount_allocated > payment_total THEN
        RAISE EXCEPTION 'Le total affecté dépasse le montant du paiement'
            USING ERRCODE = 'check_violation';
    END IF;
    IF charge_allocated + NEW.amount_allocated > charge_total THEN
        RAISE EXCEPTION 'Le total encaissé dépasse le montant de la charge'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION protect_payment_lifecycle()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status = 'CANCELLED' AND NEW.status <> 'CANCELLED' THEN
        RAISE EXCEPTION 'Un paiement annulé ne peut pas être réactivé'
            USING ERRCODE = 'check_violation';
    END IF;
    IF OLD.status = 'CONFIRMED' AND NEW.status = 'CANCELLED'
       AND NOT EXISTS (SELECT 1 FROM payment_cancellation WHERE payment_id = OLD.id) THEN
        RAISE EXCEPTION 'L''annulation doit être enregistrée avec son motif avant le changement de statut'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_payment_lifecycle
    BEFORE UPDATE OF status ON payment
    FOR EACH ROW EXECUTE FUNCTION protect_payment_lifecycle();

CREATE OR REPLACE FUNCTION protect_student_charge()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Une créance scolaire ne peut pas être supprimée physiquement'
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.amount_due <> OLD.amount_due AND EXISTS (
        SELECT 1 FROM payment_allocation pa
        JOIN payment p ON p.id = pa.payment_id
        WHERE pa.student_charge_id = OLD.id AND p.status = 'CONFIRMED'
    ) THEN
        RAISE EXCEPTION 'Le montant d''une créance déjà réglée en partie ne peut pas être modifié'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_student_charge
    BEFORE UPDATE OR DELETE ON student_charge
    FOR EACH ROW EXECUTE FUNCTION protect_student_charge();
