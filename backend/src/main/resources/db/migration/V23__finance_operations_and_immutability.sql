-- Astra-School — exploitation financière, numérotation et protection des pièces
CREATE SEQUENCE payment_number_seq START WITH 1;
CREATE SEQUENCE receipt_number_seq START WITH 1;

CREATE INDEX ix_fee_schedule_year ON fee_schedule (academic_year_id, fee_type_id);
CREATE INDEX ix_payment_allocation_charge ON payment_allocation (student_charge_id);
CREATE INDEX ix_receipt_issued_at ON receipt (issued_at DESC);

-- Les paiements confirmés ne sont jamais supprimés physiquement.
CREATE OR REPLACE FUNCTION prevent_financial_record_deletion()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Les écritures financières sont conservées ; utilisez la procédure d''annulation.';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_payment_no_delete
    BEFORE DELETE ON payment FOR EACH ROW EXECUTE FUNCTION prevent_financial_record_deletion();
CREATE TRIGGER trg_receipt_no_delete
    BEFORE DELETE ON receipt FOR EACH ROW EXECUTE FUNCTION prevent_financial_record_deletion();
CREATE TRIGGER trg_payment_allocation_no_delete
    BEFORE DELETE ON payment_allocation FOR EACH ROW EXECUTE FUNCTION prevent_financial_record_deletion();
CREATE TRIGGER trg_payment_cancellation_no_delete
    BEFORE DELETE ON payment_cancellation FOR EACH ROW EXECUTE FUNCTION prevent_financial_record_deletion();

-- Un reçu est émis uniquement pour un paiement confirmé et son contenu reste immuable.
CREATE OR REPLACE FUNCTION validate_receipt_payment()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM payment WHERE id = NEW.payment_id AND status = 'CONFIRMED') THEN
        RAISE EXCEPTION 'Un reçu ne peut être émis que pour un paiement confirmé';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_receipt_payment
    BEFORE INSERT OR UPDATE OF payment_id ON receipt
    FOR EACH ROW EXECUTE FUNCTION validate_receipt_payment();

CREATE OR REPLACE FUNCTION prevent_receipt_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Un reçu émis est immuable ; toute correction doit être tracée séparément.';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_receipt_immutable
    BEFORE UPDATE ON receipt FOR EACH ROW EXECUTE FUNCTION prevent_receipt_mutation();

-- Les barèmes ayant déjà produit des créances ne peuvent pas être réécrits.
CREATE OR REPLACE FUNCTION protect_used_fee_schedule()
RETURNS TRIGGER AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM student_charge WHERE fee_schedule_id = OLD.id) THEN
        RAISE EXCEPTION 'Ce barème a déjà généré des créances ; créez un nouveau barème ou annulez les créances selon une procédure tracée.';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_used_fee_schedule
    BEFORE UPDATE OR DELETE ON fee_schedule
    FOR EACH ROW EXECUTE FUNCTION protect_used_fee_schedule();
