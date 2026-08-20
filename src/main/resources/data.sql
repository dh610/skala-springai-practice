INSERT INTO orders (id, owner_id, product, status, eta)
VALUES
    ('12345', 'user1', '무선 키보드', '배송중', '2026-08-22'),
    ('99999', 'user2', '노이즈 캔슬링 헤드폰', '배송완료', '2026-08-19')
ON CONFLICT (id) DO UPDATE SET
    owner_id = EXCLUDED.owner_id,
    product = EXCLUDED.product,
    status = EXCLUDED.status,
    eta = EXCLUDED.eta;
