ALTER TABLE payment_transactions ADD COLUMN superseded_at TIMESTAMPTZ;

-- Giữ chứng từ trùng để đối soát. Một bản khai chưa được xác nhận chỉ được
-- đánh dấu trùng khi đợt sau có cùng mã giao dịch, phương thức và số tiền.
WITH transaction_totals AS (
    SELECT payment_id, SUM(declared_amount) AS declared_total
    FROM payment_transactions
    GROUP BY payment_id
), duplicates AS (
    UPDATE payment_transactions AS earlier
    SET superseded_at = CURRENT_TIMESTAMP
    FROM payments AS payment
    JOIN transaction_totals AS totals ON totals.payment_id = payment.id
    WHERE earlier.payment_id = payment.id
      AND payment.status IN ('DECLARED_PENDING_WORKER', 'DISPUTED')
      AND payment.declared_amount = totals.declared_total
      AND earlier.worker_confirm_status IS NULL
      AND earlier.worker_confirmed_at IS NULL
      AND earlier.worker_received_amount IS NULL
      AND NULLIF(BTRIM(earlier.external_ref), '') IS NOT NULL
      AND EXISTS (
          SELECT 1
          FROM payment_transactions AS later
          WHERE later.payment_id = earlier.payment_id
            AND later.sequence_no > earlier.sequence_no
            AND later.external_ref = earlier.external_ref
            AND later.declared_amount = earlier.declared_amount
            AND later.payment_method = earlier.payment_method
      )
    RETURNING earlier.payment_id, earlier.declared_amount
), duplicate_totals AS (
    SELECT payment_id, SUM(declared_amount) AS duplicate_amount
    FROM duplicates
    GROUP BY payment_id
)
UPDATE payments AS payment
SET declared_amount = payment.declared_amount - totals.duplicate_amount
FROM duplicate_totals AS totals
WHERE payment.id = totals.payment_id;
