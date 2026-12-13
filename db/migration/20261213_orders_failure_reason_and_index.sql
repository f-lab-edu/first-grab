-- PR #31: 주문 실패 사유, 보상 완료 시각
ALTER TABLE orders
    ADD COLUMN failure_reason VARCHAR(50) NULL,
    ADD COLUMN compensated_at DATETIME(6) NULL;
