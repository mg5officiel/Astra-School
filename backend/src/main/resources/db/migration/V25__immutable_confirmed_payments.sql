-- Astra-School — immutabilité stricte des encaissements et affectations
-- Après confirmation, seule l'annulation métier est autorisée sur un paiement.
CREATE OR REPLACE FUNCTION protect_confirmed_payment()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status = 'CANCELLED' THEN
        RAISE EXCEPTION 'Un paiement annulé est immuable'
            USING ERRCODE = 'check_violation';
    END IF;

    IF ROW(NEW.payment_number, NEW.enrollment_id, NEW.amount, NEW.payment_method,
           NEW.paid_at, NEW.reference, NEW.received_by, NEW.notes, NEW.created_at)
       IS DISTINCT FROM
       ROW(OLD.payment_number, OLD.enrollment_id, OLD.amount, OLD.payment_method,
           OLD.paid_at, OLD.reference, OLD.received_by, OLD.notes, OLD.created_at) THEN
        RAISE EXCEPTION 'Les données d''un paiement confirmé ne peuvent pas être réécrites'
            USING ERRCODE = 'check_violation';
    END IF;

    IF NEW.status NOT IN ('CONFIRMED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Transition de statut de paiement interdite'
            USING ERRCODE = 'check_violation';
    END IF;

    IF OLD.status = 'CONFIRMED' AND NEW.status = 'CANCELLED'
       AND NOT EXISTS (
           SELECT 1 FROM payment_cancellation WHERE payment_id = OLD.id
       ) THEN
        RAISE EXCEPTION 'L''annulation doit être enregistrée avec son motif'
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_confirmed_payment
    BEFORE UPDATE ON payment
    FOR EACH ROW EXECUTE FUNCTION protect_confirmed_payment();

-- Une affectation validée est une écriture comptable : elle ne se modifie pas.
-- Une correction passe par l'annulation du paiement puis un nouvel encaissement.
CREATE OR REPLACE FUNCTION prevent_payment_allocation_update()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Une affectation de paiement est immuable ; annulez le paiement pour la corriger'
        USING ERRCODE = 'check_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_payment_allocation_immutable
    BEFORE UPDATE ON payment_allocation
    FOR EACH ROW EXECUTE FUNCTION prevent_payment_allocation_update();

-- Le motif et l'auteur d'une annulation constituent la piste d'audit.
CREATE OR REPLACE FUNCTION prevent_payment_cancellation_update()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'La trace d''annulation est immuable'
        USING ERRCODE = 'check_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_payment_cancellation_immutable
    BEFORE UPDATE ON payment_cancellation
    FOR EACH ROW EXECUTE FUNCTION prevent_payment_cancellation_update();
