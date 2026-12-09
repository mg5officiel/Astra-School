-- Astra-School — rattachement des opérations financières aux utilisateurs
ALTER TABLE payment
    ADD CONSTRAINT fk_payment_received_by
    FOREIGN KEY (received_by) REFERENCES app_user(id) ON DELETE SET NULL;

ALTER TABLE payment_cancellation
    ADD CONSTRAINT fk_payment_cancellation_actor
    FOREIGN KEY (cancelled_by) REFERENCES app_user(id) ON DELETE SET NULL;

ALTER TABLE receipt
    ADD CONSTRAINT fk_receipt_issuer
    FOREIGN KEY (issued_by) REFERENCES app_user(id) ON DELETE SET NULL;
