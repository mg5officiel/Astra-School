-- Astra-School — frais scolaires et encaissements

CREATE TABLE fee_type (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(30) NOT NULL UNIQUE,
    label VARCHAR(120) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE fee_schedule (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id),
    fee_type_id UUID NOT NULL REFERENCES fee_type(id),
    class_level_id UUID REFERENCES class_level(id),
    amount NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    due_date DATE,
    is_mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_fee_schedule UNIQUE NULLS NOT DISTINCT
        (academic_year_id, fee_type_id, class_level_id)
);

CREATE TABLE student_charge (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL REFERENCES enrollment(id),
    fee_schedule_id UUID NOT NULL REFERENCES fee_schedule(id),
    amount_due NUMERIC(14, 2) NOT NULL CHECK (amount_due >= 0),
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'UNPAID'
        CHECK (status IN ('UNPAID', 'PARTIAL', 'PAID', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_charge_enrollment_schedule UNIQUE (enrollment_id, fee_schedule_id)
);
CREATE INDEX ix_student_charge_enrollment ON student_charge (enrollment_id, status);

-- Barrière de cohérence côté base : la scolarité ne peut jamais être affectée
-- à un élève déclaré REGULIER. La tenue et la masse de garantie restent communes.
CREATE OR REPLACE FUNCTION validate_student_charge_rules()
RETURNS TRIGGER AS $$
DECLARE
    enrollment_status VARCHAR(20);
    enrollment_year UUID;
    enrollment_level UUID;
    schedule_year UUID;
    schedule_level UUID;
    fee_code VARCHAR(30);
BEGIN
    SELECT e.student_status, e.academic_year_id, sc.class_level_id,
           fs.academic_year_id, fs.class_level_id, ft.code
      INTO enrollment_status, enrollment_year, enrollment_level,
           schedule_year, schedule_level, fee_code
      FROM enrollment e
      JOIN school_class sc ON sc.id = e.school_class_id
      JOIN fee_schedule fs ON fs.id = NEW.fee_schedule_id
      JOIN fee_type ft ON ft.id = fs.fee_type_id
     WHERE e.id = NEW.enrollment_id;

    IF enrollment_status IS NULL OR fee_code IS NULL THEN
        RAISE EXCEPTION 'Inscription ou type de frais introuvable';
    END IF;

    IF enrollment_year <> schedule_year THEN
        RAISE EXCEPTION 'Le barème de frais ne correspond pas à l''année scolaire de l''inscription'
            USING ERRCODE = 'check_violation';
    END IF;

    IF schedule_level IS NOT NULL AND schedule_level <> enrollment_level THEN
        RAISE EXCEPTION 'Le barème de frais ne correspond pas au niveau de la classe'
            USING ERRCODE = 'check_violation';
    END IF;

    IF fee_code = 'SCOLARITE' AND enrollment_status <> 'NON_REGULIER' THEN
        RAISE EXCEPTION 'Les frais de scolarité concernent uniquement les élèves non réguliers'
            USING ERRCODE = 'check_violation';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_student_charge_rules
    BEFORE INSERT OR UPDATE OF enrollment_id, fee_schedule_id
    ON student_charge
    FOR EACH ROW EXECUTE FUNCTION validate_student_charge_rules();

CREATE TABLE payment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_number VARCHAR(50) NOT NULL UNIQUE,
    enrollment_id UUID NOT NULL REFERENCES enrollment(id),
    amount NUMERIC(14, 2) NOT NULL CHECK (amount > 0),
    payment_method VARCHAR(20) NOT NULL
        CHECK (payment_method IN ('CASH', 'BANK_TRANSFER', 'MOBILE_MONEY', 'CHEQUE', 'OTHER')),
    paid_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reference VARCHAR(120),
    received_by UUID,
    notes TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED'
        CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_payment_enrollment_date ON payment (enrollment_id, paid_at DESC);

CREATE TABLE payment_allocation (
    payment_id UUID NOT NULL REFERENCES payment(id),
    student_charge_id UUID NOT NULL REFERENCES student_charge(id),
    amount_allocated NUMERIC(14, 2) NOT NULL CHECK (amount_allocated > 0),
    PRIMARY KEY (payment_id, student_charge_id)
);

CREATE TABLE payment_cancellation (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id UUID NOT NULL UNIQUE REFERENCES payment(id),
    reason TEXT NOT NULL,
    cancelled_by UUID,
    cancelled_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Un reçu est un document numéroté associé à un encaissement confirmé.
CREATE TABLE receipt (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    receipt_number VARCHAR(50) NOT NULL UNIQUE,
    payment_id UUID NOT NULL UNIQUE REFERENCES payment(id),
    issued_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    issued_by UUID,
    document_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb
);

INSERT INTO fee_type (code, label, description) VALUES
    ('SCOLARITE', 'Frais de scolarité', 'À appliquer uniquement aux élèves non réguliers'),
    ('TENUE_SCOLAIRE', 'Tenue scolaire', 'À appliquer à tous les élèves'),
    ('MASSE_GARANTIE', 'Masse de garantie', 'À appliquer à tous les élèves');


-- Empêche de reclasser un élève en régulier tant qu'une charge de scolarité
-- existe sur son inscription. Il faut d'abord corriger/annuler cette charge.
CREATE OR REPLACE FUNCTION protect_enrollment_financial_status()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.student_status = 'REGULIER' AND OLD.student_status <> 'REGULIER'
       AND EXISTS (
           SELECT 1
             FROM student_charge ch
             JOIN fee_schedule fs ON fs.id = ch.fee_schedule_id
             JOIN fee_type ft ON ft.id = fs.fee_type_id
            WHERE ch.enrollment_id = NEW.id
              AND ft.code = 'SCOLARITE'
              AND ch.status <> 'CANCELLED'
       ) THEN
        RAISE EXCEPTION 'Impossible de rendre cet élève régulier tant qu''une charge de scolarité active existe'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_enrollment_financial_status
    BEFORE UPDATE OF student_status ON enrollment
    FOR EACH ROW EXECUTE FUNCTION protect_enrollment_financial_status();

-- Contrôle le cumul des affectations d'un paiement et d'une créance.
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
        RAISE EXCEPTION 'Le paiement doit être confirmé avant affectation';
    END IF;

    SELECT amount_due, enrollment_id INTO charge_total, charge_enrollment
      FROM student_charge WHERE id = NEW.student_charge_id
      FOR UPDATE;
    IF charge_total IS NULL THEN
        RAISE EXCEPTION 'La charge scolaire est introuvable';
    END IF;

    IF payment_enrollment <> charge_enrollment THEN
        RAISE EXCEPTION 'Un paiement ne peut être affecté qu''aux charges de la même inscription';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        SELECT COALESCE(SUM(amount_allocated), 0)
          INTO payment_allocated
          FROM payment_allocation
         WHERE payment_id = NEW.payment_id
           AND NOT (payment_id = OLD.payment_id AND student_charge_id = OLD.student_charge_id);

        SELECT COALESCE(SUM(amount_allocated), 0)
          INTO charge_allocated
          FROM payment_allocation
         WHERE student_charge_id = NEW.student_charge_id
           AND NOT (payment_id = OLD.payment_id AND student_charge_id = OLD.student_charge_id);
    ELSE
        SELECT COALESCE(SUM(amount_allocated), 0)
          INTO payment_allocated
          FROM payment_allocation
         WHERE payment_id = NEW.payment_id;

        SELECT COALESCE(SUM(amount_allocated), 0)
          INTO charge_allocated
          FROM payment_allocation
         WHERE student_charge_id = NEW.student_charge_id;
    END IF;

    IF payment_allocated + NEW.amount_allocated > payment_total THEN
        RAISE EXCEPTION 'Le total affecté dépasse le montant du paiement';
    END IF;
    IF charge_allocated + NEW.amount_allocated > charge_total THEN
        RAISE EXCEPTION 'Le total encaissé dépasse le montant de la charge';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_validate_payment_allocation
    BEFORE INSERT OR UPDATE ON payment_allocation
    FOR EACH ROW EXECUTE FUNCTION validate_payment_allocation();
