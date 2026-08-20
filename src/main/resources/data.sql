-- 상품 속성 — 반품 가능 여부는 정책이 아니라 데이터다.
INSERT INTO products (code, name, category, returnable, return_fee, block_reason)
VALUES
    ('KB-100', '무선 키보드',            '주변기기', TRUE,  3000, NULL),
    ('EP-200', '유선 이어폰',            '주변기기', TRUE,  3000, NULL),
    ('HY-300', '칫솔 살균기',            '위생용품', FALSE,    0,
        '위생용품은 개봉 여부와 관계없이 반품이 제한됩니다.'),
    ('LT-400', '스탠드 조명',            '생활가전', TRUE,  3000, NULL),
    ('HP-500', '노이즈 캔슬링 헤드폰',   '음향기기', TRUE,  3000, NULL)
ON CONFLICT (code) DO UPDATE SET
    name = EXCLUDED.name,
    category = EXCLUDED.category,
    returnable = EXCLUDED.returnable,
    return_fee = EXCLUDED.return_fee,
    block_reason = EXCLUDED.block_reason;

-- 회원 등급 — user1은 GOLD(연 2회 면제 중 1회 사용), user2는 BASIC.
INSERT INTO members (user_id, tier, exemption_used, exemption_year)
VALUES
    ('user1', 'GOLD',  1, 2026),
    ('user2', 'BASIC', 0, 2026)
ON CONFLICT (user_id) DO UPDATE SET
    tier = EXCLUDED.tier,
    exemption_used = EXCLUDED.exemption_used,
    exemption_year = EXCLUDED.exemption_year;

-- 주문 — user1에게 반품 판정이 서로 갈리는 네 건을 준다(오늘 2026-08-20 기준).
--   12345 배송중       → 아직 수령 전이라 반품 기산 자체가 시작되지 않음
--   12300 수령 2일 경과 → 반품 가능
--   12200 위생용품      → 기간과 무관하게 반품 불가
--   12100 수령 19일 경과 → 7일 초과로 반품 불가
-- 수령일은 실행일 기준 상대값으로 넣는다 — 날짜가 지나도 판정 시나리오가 그대로 유지된다.
INSERT INTO orders (id, owner_id, product, status, eta, product_code, delivered_at, amount)
VALUES
    ('12345', 'user1', '무선 키보드',          '배송중',   '2026-08-22', 'KB-100', NULL,                   89000),
    ('12300', 'user1', '유선 이어폰',          '배송완료', '2026-08-18', 'EP-200', CURRENT_DATE - 2,       32000),
    ('12400', 'user1', '보조 배터리',          '배송완료', '2026-08-19', 'KB-100', CURRENT_DATE - 1,       28000),
    ('12200', 'user1', '칫솔 살균기',          '배송완료', '2026-08-17', 'HY-300', CURRENT_DATE - 3,       45000),
    ('12100', 'user1', '스탠드 조명',          '배송완료', '2026-08-01', 'LT-400', CURRENT_DATE - 19,      56000),
    ('99999', 'user2', '노이즈 캔슬링 헤드폰', '배송완료', '2026-08-19', 'HP-500', CURRENT_DATE - 1,      249000)
ON CONFLICT (id) DO UPDATE SET
    owner_id = EXCLUDED.owner_id,
    product = EXCLUDED.product,
    status = EXCLUDED.status,
    eta = EXCLUDED.eta,
    product_code = EXCLUDED.product_code,
    delivered_at = EXCLUDED.delivered_at,
    amount = EXCLUDED.amount;

-- 배송 추적 이력 — 재실행해도 중복되지 않도록 주문 단위로 지우고 다시 넣는다.
DELETE FROM shipment_events WHERE order_id IN ('12345', '12300');
INSERT INTO shipment_events (order_id, occurred_at, location, status)
VALUES
    ('12345', '2026-08-19 18:40+09', '파주 허브',           '집화완료'),
    ('12345', '2026-08-20 07:15+09', '서울 강남 물류센터',  '간선하차'),
    ('12345', '2026-08-20 10:02+09', '강남 배송지점',       '배송출발'),
    ('12300', '2026-08-17 19:20+09', '파주 허브',           '집화완료'),
    ('12300', '2026-08-18 08:05+09', '강남 배송지점',       '배송출발'),
    ('12300', '2026-08-18 13:41+09', '수령지',              '배송완료');
