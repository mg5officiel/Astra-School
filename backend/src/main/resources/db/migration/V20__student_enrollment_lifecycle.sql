-- Astra-School — annulation motivée et traçabilité des inscriptions

CREATE TABLE enrollment_cancellation (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id UUID NOT NULL UNIQUE REFERENCES enrollment(id) ON DELETE RESTRICT,
    reason TEXT NOT NULL CHECK (length(trim(reason)) > 0),
    cancelled_by UUID NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    cancelled_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ix_enrollment_cancellation_date
    ON enrollment_cancellation(cancelled_at DESC);

-- Une inscription annulée reste conservée et ne peut pas être réactivée silencieusement.
CREATE OR REPLACE FUNCTION protect_enrollment_cancellation()
RETURNS TRIGGER AS $$
BEGIN
    IF OLD.status = 'CANCELLED' AND NEW.status <> 'CANCELLED' THEN
        RAISE EXCEPTION 'Une inscription annulée ne peut pas être réactivée'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_protect_enrollment_cancellation
    BEFORE UPDATE OF status ON enrollment
    FOR EACH ROW EXECUTE FUNCTION protect_enrollment_cancellation();
