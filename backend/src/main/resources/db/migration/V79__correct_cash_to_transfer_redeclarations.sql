-- Một số khoản được sửa từ tiền mặt sang chuyển khoản, giữ nguyên mã
-- giao dịch và số tiền. Giữ cả hai bản ghi nhưng chỉ tính bản có biên lai.
WITH replacements AS (
    UPDATE payment_transactions AS cash
    SET superseded_at = CURRENT_TIMESTAMP
    FROM payments AS payment
    JOIN payment_transactions AS transfer ON transfer.payment_id = payment.id
    WHERE cash.payment_id = payment.id
      AND payment.status IN ('DECLARED_PENDING_WORKER', 'DISPUTED')
      AND COALESCE(payment.confirmed_received_amount, 0) = 0
      AND payment.agreed_amount > 0
      AND payment.declared_amount = payment.agreed_amount * 2
      AND payment.payment_method = 'BANK_TRANSFER'
      AND transfer.declared_at = payment.declared_at
      AND transfer.payment_method = payment.payment_method
      AND transfer.external_ref = payment.external_ref
      AND transfer.declared_amount = payment.agreed_amount
      AND transfer.payment_proof_url = payment.payment_proof_url
      AND NULLIF(BTRIM(transfer.payment_proof_url), '') IS NOT NULL
      AND transfer.worker_confirm_status IS NULL
      AND transfer.worker_confirmed_at IS NULL
      AND transfer.worker_received_amount IS NULL
      AND transfer.superseded_at IS NULL
      AND cash.sequence_no < transfer.sequence_no
      AND cash.payment_method = 'CASH'
      AND cash.external_ref = transfer.external_ref
      AND NULLIF(BTRIM(cash.external_ref), '') IS NOT NULL
      AND cash.declared_amount = transfer.declared_amount
      AND NULLIF(BTRIM(cash.payment_proof_url), '') IS NULL
      AND cash.worker_confirm_status IS NULL
      AND cash.worker_confirmed_at IS NULL
      AND cash.worker_received_amount IS NULL
      AND cash.superseded_at IS NULL
      AND 2 = (
          SELECT COUNT(*)
          FROM payment_transactions AS active
          WHERE active.payment_id = payment.id AND active.superseded_at IS NULL
      )
    RETURNING cash.payment_id, cash.declared_amount
)
UPDATE payments AS payment
SET declared_amount = payment.declared_amount - replacements.declared_amount
FROM replacements
WHERE payment.id = replacements.payment_id;
