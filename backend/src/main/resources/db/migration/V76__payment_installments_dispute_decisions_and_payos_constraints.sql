-- =============================================================================
-- Migration V76: Chuẩn hóa Payment nhiều đợt, Lịch sử Phán quyết Dispute,
--                và Ràng buộc miền giá trị cho payos_orders & payments
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Mở rộng bảng payments: thêm số tiền Worker xác nhận đã nhận, số dư còn thiếu,
--    và ràng buộc CHECK cho worker_confirm_status
-- -----------------------------------------------------------------------------
ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS confirmed_received_amount NUMERIC(15, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS remaining_amount NUMERIC(15, 2) NOT NULL DEFAULT 0;

-- Backfill dữ liệu hiện có từ status & agreed_amount / declared_amount
UPDATE payments
SET
    confirmed_received_amount = CASE
        WHEN status = 'CONFIRMED_FULL' THEN COALESCE(declared_amount, agreed_amount, 0)
        ELSE 0
    END,
    remaining_amount = CASE
        WHEN status = 'CONFIRMED_FULL' THEN GREATEST(0, COALESCE(agreed_amount, 0) - COALESCE(declared_amount, agreed_amount, 0))
        ELSE GREATEST(0, COALESCE(agreed_amount, 0))
    END;

-- Chuẩn hóa giá trị worker_confirm_status cũ (nếu có) trước khi gắn CHECK
UPDATE payments
SET worker_confirm_status = CASE UPPER(TRIM(worker_confirm_status))
    WHEN 'CONFIRMED_FULL' THEN 'RECEIVED_FULL'
    WHEN 'RECEIVED_FULL' THEN 'RECEIVED_FULL'
    WHEN 'CONFIRMED_PARTIAL' THEN 'RECEIVED_PARTIAL'
    WHEN 'RECEIVED_PARTIAL' THEN 'RECEIVED_PARTIAL'
    WHEN 'DISPUTED' THEN 'NOT_RECEIVED'
    WHEN 'NOT_RECEIVED' THEN 'NOT_RECEIVED'
    ELSE NULL
END
WHERE worker_confirm_status IS NOT NULL;

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_worker_confirm_status;
ALTER TABLE payments ADD CONSTRAINT chk_payments_worker_confirm_status
    CHECK (worker_confirm_status IS NULL OR worker_confirm_status IN ('RECEIVED_FULL', 'RECEIVED_PARTIAL', 'NOT_RECEIVED'));

-- -----------------------------------------------------------------------------
-- 2. Tạo bảng payment_transactions (Append-only từng đợt khai báo & xác nhận)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS payment_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id UUID NOT NULL REFERENCES payments(id) ON DELETE CASCADE,
    assignment_id UUID REFERENCES shift_assignments(id),
    sequence_no INTEGER NOT NULL,
    declared_amount NUMERIC(15, 2) NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    external_ref VARCHAR(255),
    payment_proof_url TEXT,
    declared_by UUID REFERENCES users(id),
    declared_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    worker_confirm_status VARCHAR(50)
        CHECK (worker_confirm_status IS NULL OR worker_confirm_status IN ('RECEIVED_FULL', 'RECEIVED_PARTIAL', 'NOT_RECEIVED')),
    worker_received_amount NUMERIC(15, 2),
    worker_comment TEXT,
    worker_confirmed_by UUID REFERENCES users(id),
    worker_confirmed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payment_transactions_seq UNIQUE (payment_id, sequence_no)
);

CREATE INDEX IF NOT EXISTS idx_payment_transactions_payment_id ON payment_transactions(payment_id);
CREATE INDEX IF NOT EXISTS idx_payment_transactions_assignment_id ON payment_transactions(assignment_id);

-- Backfill đợt 1 cho các payment đã có declared_amount
INSERT INTO payment_transactions (
    payment_id, assignment_id, sequence_no, declared_amount, payment_method,
    external_ref, payment_proof_url, declared_at, worker_confirm_status,
    worker_received_amount, worker_comment, worker_confirmed_at, created_at
)
SELECT
    p.id, p.assignment_id, 1, p.declared_amount, COALESCE(p.payment_method, 'CASH'),
    p.external_ref, p.payment_proof_url, COALESCE(p.declared_at, p.created_at, CURRENT_TIMESTAMP),
    p.worker_confirm_status,
    CASE
        WHEN p.status = 'CONFIRMED_FULL' THEN COALESCE(p.declared_amount, p.agreed_amount, 0)
        WHEN p.worker_confirm_status = 'NOT_RECEIVED' THEN 0
        ELSE NULL
    END,
    p.worker_comment,
    p.worker_confirmed_at,
    COALESCE(p.declared_at, p.created_at, CURRENT_TIMESTAMP)
FROM payments p
WHERE p.declared_amount IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM payment_transactions pt WHERE pt.payment_id = p.id
  );

-- -----------------------------------------------------------------------------
-- 3. Mở rộng disputes & tạo bảng append-only dispute_decisions (không ghi đè lịch sử)
-- -----------------------------------------------------------------------------
ALTER TABLE disputes
    ADD COLUMN IF NOT EXISTS final_outcome dispute_outcome,
    ADD COLUMN IF NOT EXISTS adjusted_amount NUMERIC(15, 2);

CREATE TABLE IF NOT EXISTS dispute_decisions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    dispute_id UUID NOT NULL REFERENCES disputes(id) ON DELETE CASCADE,
    decision_level VARCHAR(20) NOT NULL CHECK (decision_level IN ('LEVEL_1', 'LEVEL_2_FINAL')),
    decided_by UUID NOT NULL REFERENCES users(id),
    decider_role VARCHAR(30) NOT NULL,
    outcome VARCHAR(30) NOT NULL CHECK (outcome IN ('EO_FAULT', 'WORKER_FAULT', 'PARTIAL', 'UNVERIFIED', 'UPHOLD')),
    effective_outcome VARCHAR(30) NOT NULL CHECK (effective_outcome IN ('EO_FAULT', 'WORKER_FAULT', 'PARTIAL', 'UNVERIFIED')),
    adjusted_amount NUMERIC(15, 2),
    rationale TEXT NOT NULL,
    penalty_waiver_reason VARCHAR(500),
    payment_status_before VARCHAR(40),
    payment_status_after VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_dispute_decisions_dispute_id ON dispute_decisions(dispute_id, created_at);

-- -----------------------------------------------------------------------------
-- 4. Ràng buộc miền giá trị cho payos_orders (plan_type & status)
-- -----------------------------------------------------------------------------
UPDATE payos_orders
SET status = UPPER(TRIM(status))
WHERE status IS NOT NULL;

UPDATE payos_orders
SET status = 'PENDING'
WHERE status IS NULL OR status NOT IN ('PENDING', 'PAID', 'CANCELLED', 'EXPIRED', 'FAILED');

ALTER TABLE payos_orders DROP CONSTRAINT IF EXISTS chk_payos_orders_status;
ALTER TABLE payos_orders ADD CONSTRAINT chk_payos_orders_status
    CHECK (status IN ('PENDING', 'PAID', 'CANCELLED', 'EXPIRED', 'FAILED'));

ALTER TABLE payos_orders DROP CONSTRAINT IF EXISTS chk_payos_orders_plan_type;
ALTER TABLE payos_orders ADD CONSTRAINT chk_payos_orders_plan_type
    CHECK (plan_type IN ('FREE_TRIAL', 'INVITE_ONLY', 'MATCHING_PLUS', 'ENTERPRISE'));

-- -----------------------------------------------------------------------------
-- 5. RLS deny-all mặc định & cấp quyền backend cho 2 bảng mới (đồng bộ V6/V12)
-- -----------------------------------------------------------------------------
ALTER TABLE payment_transactions ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "deny_anon" ON payment_transactions;
DROP POLICY IF EXISTS "deny_authenticated" ON payment_transactions;
CREATE POLICY "deny_anon" ON payment_transactions FOR ALL TO anon USING (false);
CREATE POLICY "deny_authenticated" ON payment_transactions FOR ALL TO authenticated USING (false);

ALTER TABLE dispute_decisions ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "deny_anon" ON dispute_decisions;
DROP POLICY IF EXISTS "deny_authenticated" ON dispute_decisions;
CREATE POLICY "deny_anon" ON dispute_decisions FOR ALL TO anon USING (false);
CREATE POLICY "deny_authenticated" ON dispute_decisions FOR ALL TO authenticated USING (false);

GRANT ALL ON payment_transactions TO postgres;
GRANT ALL ON dispute_decisions TO postgres;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        GRANT ALL ON payment_transactions TO service_role;
        GRANT ALL ON dispute_decisions TO service_role;
    END IF;
END $$;
