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
    fee_code VARCHAR(30);
BEGIN
    SELECT e.student_status, ft.code
      INTO enrollment_status, fee_code
      FROM enrollment e
      JOIN fee_schedule fs ON fs.id = NEW.fee_schedule_id
      JOIN fee_type ft ON ft.id = fs.fee_type_id
     WHERE e.id = NEW.enrollment_id;

    IF enrollment_status IS NULL OR fee_code IS NULL THEN
        RAISE EXCEPTION 'Inscription ou type de frais introuvable';
    END IF;

    IF fee_code = 'SCOLARITE' AND enrollment_status <> 'NON_REGULIER' THEN
        RAISE EXCEPTION 'Les frais de scolarité concernent uniquement les élèves non réguliers'
            USING ERRCODE = 'check_violation';
    END IF;

    IF fee_code IN ('TENUE_SCOLAIRE', 'MASSE_GARANTIE') THEN
        -- Ces frais sont autorisés pour les deux statuts d'élèves.
        RETURN NEW;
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
