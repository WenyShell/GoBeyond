-- =====================================================================
-- GoBeyond 真实业务演示数据可重入种子脚本 (MySQL 8.0+)
-- 脚本名称: 20261227_01_seed_wyx12345_orders_inquiries.sql
-- 适用场景: 为演示账号 wyx12345 写入 8 条近 6 个月多状态订单与 6 条多来源咨询记录
-- 幂等保证:
--   1. 动态查询 user.id (username = 'wyx12345')、tour.id/title/image/price 及 destination.id；
--   2. 使用固定唯一 order_no / inquiry_no 配合 INSERT IGNORE，连续执行多次 0 报错、0 重复数据；
--   3. 严禁清空、覆盖或修改已有用户及其他业务数据。
-- =====================================================================

SET @wyx_user_id := (
    SELECT id FROM `user` WHERE username = 'wyx12345' AND is_deleted = 0 LIMIT 1
);
SET @wyx_name := COALESCE(
    (SELECT NULLIF(TRIM(real_name), '') FROM `user` WHERE id = @wyx_user_id),
    'wyx12345'
);
SET @wyx_phone := COALESCE(
    (SELECT NULLIF(TRIM(phone), '') FROM `user` WHERE id = @wyx_user_id),
    '18912916673'
);
SET @wyx_email := COALESCE(
    (SELECT NULLIF(TRIM(email), '') FROM `user` WHERE id = @wyx_user_id),
    'yw9733862@gmail.com'
);
SET @advisor_id := (
    SELECT id FROM `user` WHERE role = 1 AND is_deleted = 0 ORDER BY id ASC LIMIT 1
);

-- ========================================
-- 1. 为 wyx12345 写入 8 条真实订单（覆盖 2026-07 至 2026-12，覆盖状态 0/1/2/3/4）
-- ========================================

-- 1) 2026-07 桂林 · 已完成(3)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20260712WYX001', u.id, t.id, t.title, t.image,
    '2026-07-24', '2026-07-28', t.duration,
    2, 0, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2, 2), 200.00, ROUND(t.price * 2 - 200.00, 2), ROUND(t.price * 2 - 200.00, 2),
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '希望安排漓江竹筏靠前排座位，酒店尽量近阳朔西街。',
    3, 1, '2026-07-12 10:21:05', 'wechat', 'WX20260712102105001',
    '2026-07-12 11:00:00', NULL, NULL, '2026-07-28 19:30:00',
    '2026-07-12 10:15:20', '2026-07-28 19:30:00'
FROM `user` u
JOIN `tour` t ON t.title = '桂林漓江遇龙河山水5日诗画游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 2) 2026-08 大理 · 已完成(3)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20260808WYX002', u.id, t.id, t.title, t.image,
    '2026-08-18', '2026-08-21', t.duration,
    2, 0, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2, 2), 0.00, ROUND(t.price * 2, 2), ROUND(t.price * 2, 2),
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '洱海海景房优先高层无遮挡，需要大理站接站服务。',
    3, 1, '2026-08-08 15:48:33', 'alipay', 'ALI20260808154833002',
    '2026-08-08 16:30:00', NULL, NULL, '2026-08-21 18:00:00',
    '2026-08-08 15:42:10', '2026-08-21 18:00:00'
FROM `user` u
JOIN `tour` t ON t.title = '大理洱海环湖慢生活4日自由风小团' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 3) 2026-09 新疆喀纳斯 · 已完成(3)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20260914WYX003', u.id, t.id, t.title, t.image,
    '2026-09-25', '2026-09-30', t.duration,
    2, 0, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2, 2), 300.00, ROUND(t.price * 2 - 300.00, 2), ROUND(t.price * 2 - 300.00, 2),
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '禾木小木屋优先安排暖气充足的独立木屋，携带摄影三脚架。',
    3, 1, '2026-09-14 09:35:12', 'wechat', 'WX20260914093512003',
    '2026-09-14 10:15:00', NULL, NULL, '2026-09-30 21:00:00',
    '2026-09-14 09:20:45', '2026-09-30 21:00:00'
FROM `user` u
JOIN `tour` t ON t.title = '新疆喀纳斯禾木金秋秘境6日深度游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 4) 2026-10 九寨沟 · 已完成(3)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20261011WYX004', u.id, t.id, t.title, t.image,
    '2026-10-22', '2026-10-25', t.duration,
    1, 0, t.price, ROUND(t.price * 0.5, 2),
    t.price, 0.00, t.price, t.price,
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '黄龙九寨高铁站接站，单人出行可同性拼房。',
    3, 1, '2026-10-11 19:12:40', 'alipay', 'ALI20261011191240004',
    '2026-10-11 20:00:00', NULL, NULL, '2026-10-25 20:10:00',
    '2026-10-11 19:08:30', '2026-10-25 20:10:00'
FROM `user` u
JOIN `tour` t ON t.title = '九寨沟黄龙童话彩林4日摄影游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 5) 2026-11 江南乌镇 · 已取消(4)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20261106WYX005', u.id, t.id, t.title, t.image,
    '2026-11-20', '2026-11-22', t.duration,
    2, 1, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2 + t.price * 0.5, 2), 100.00, ROUND(t.price * 2.5 - 100.00, 2), 0.00,
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '带一位7岁小朋友，希望入住西栅景区内水乡亲子客栈。',
    4, 0, NULL, NULL, NULL,
    NULL, '2026-11-08 09:45:00', '临时出差行程冲突，计划改期后再预订', NULL,
    '2026-11-06 14:30:00', '2026-11-08 09:45:00'
FROM `user` u
JOIN `tour` t ON t.title = '江南乌镇西塘水乡3日亲子人文游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 6) 2026-11 丽江 · 已确认(2)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20261124WYX006', u.id, t.id, t.title, t.image,
    '2027-01-08', '2027-01-13', t.duration,
    2, 0, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2, 2), 200.00, ROUND(t.price * 2 - 200.00, 2), ROUND(t.price * 2 - 200.00, 2),
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '请提前锁定玉龙雪山冰川公园大索道票，准备氧气瓶。',
    2, 1, '2026-11-24 20:22:18', 'wechat', 'WX20261124202218006',
    '2026-11-25 09:30:00', NULL, NULL, NULL,
    '2026-11-24 20:16:50', '2026-11-25 09:30:00'
FROM `user` u
JOIN `tour` t ON t.title = '丽江玉龙雪山蓝月谷6日人文游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 7) 2026-12 三亚 · 已付款(1)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20261215WYX007', u.id, t.id, t.title, t.image,
    '2027-01-22', '2027-01-26', t.duration,
    2, 1, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2 + t.price * 0.5, 2), 247.50, ROUND(t.price * 2.5 - 247.50, 2), ROUND(t.price * 2.5 - 247.50, 2),
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '冬日避寒亲子度假，优先安排亚龙湾一线海景房。',
    1, 1, '2026-12-15 11:34:09', 'alipay', 'ALI20261215113409007',
    NULL, NULL, NULL, NULL,
    '2026-12-15 11:28:15', '2026-12-15 11:34:09'
FROM `user` u
JOIN `tour` t ON t.title = '三亚亚龙湾蔚蓝海岛5日纯玩游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 8) 2026-12 川西稻城亚丁 · 待付款(0)
INSERT IGNORE INTO `orders` (
    order_no, user_id, tour_id, tour_title, tour_image,
    departure_date, return_date, duration,
    adult_count, child_count, adult_price, child_price,
    total_amount, discount_amount, payable_amount, paid_amount,
    contact_name, contact_phone, contact_email, contact_wechat, remark,
    status, pay_status, pay_time, pay_method, pay_trade_no,
    confirm_time, cancel_time, cancel_reason, finish_time,
    create_time, update_time
)
SELECT
    'GB20261224WYX008', u.id, t.id, t.title, t.image,
    '2027-02-14', '2027-02-19', t.duration,
    2, 0, t.price, ROUND(t.price * 0.5, 2),
    ROUND(t.price * 2, 2), 0.00, ROUND(t.price * 2, 2), 0.00,
    @wyx_name, @wyx_phone, @wyx_email, 'wyx_travel', '想确认冬季亚丁长线开放情况及随车供氧配置，待确认后完成支付。',
    0, 0, NULL, NULL, NULL,
    NULL, NULL, NULL, NULL,
    '2026-12-24 18:45:00', '2026-12-24 18:45:00'
FROM `user` u
JOIN `tour` t ON t.title = '川西稻城亚丁三神山6日户外轻徒步' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;


-- ========================================
-- 2. 为 wyx12345 写入 6 条真实咨询记录
--    来源覆盖: 线路详情(2条) / 目的地详情(2条) / 通用联系页(2条)
--    状态覆盖: 4条已回复(status=2) / 2条待处理(status=0)
-- ========================================

-- 1) 线路详情 · 新疆喀纳斯 · 已回复(2)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20260902WYX001', u.id, @wyx_name, @wyx_phone, @wyx_email, 'product',
    '新疆喀纳斯', '2026-09-25', 2, '10000-15000',
    CONCAT('[source=tour_detail id=', t.id, ']\n想咨询9月下旬喀纳斯禾木6日深度游的白桦林最佳观赏期，小团每车几人，是否含景区区间车和禾木小木屋早餐？'),
    2,
    '您好！9月20日至10月5日正是喀纳斯与禾木金秋彩林巅峰期。本线路为6人以内精品SUV小团，费用已包含喀纳斯与禾木全段门票及景区区间车，禾木特色原木屋含双早且配备独立卫浴与暖气，建议携带防风冲锋衣与抓绒内胆。',
    '2026-09-02 11:08:00', @advisor_id,
    '2026-09-02 10:15:00', '2026-09-02 11:08:00'
FROM `user` u
JOIN `tour` t ON t.title = '新疆喀纳斯禾木金秋秘境6日深度游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 2) 目的地详情 · 九寨沟 · 已回复(2)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20261005WYX002', u.id, @wyx_name, @wyx_phone, @wyx_email, 'custom',
    d.name, '2026-10-22', 1, '3000-5000',
    CONCAT('[source=destination_detail id=', d.id, ']\n打算10月下旬独自去九寨沟和黄龙拍秋景，高铁到黄龙九寨站后接驳是否方便？能否安排单人拼房？'),
    2,
    '您好！川青铁路开通后，成都东至黄龙九寨站约1小时40分直达，我们安排专车在出站口无缝接驳。10月下旬正是九寨沟彩林最盛时节，支持同性拼房免单房差，并免费提供便携氧气瓶与摄影黄金机位攻略。',
    '2026-10-05 17:25:00', @advisor_id,
    '2026-10-05 16:40:00', '2026-10-05 17:25:00'
FROM `user` u
JOIN `destination` d ON d.name = '九寨沟' AND d.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 3) 线路详情 · 丽江 · 已回复(2)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20261118WYX003', u.id, @wyx_name, @wyx_phone, @wyx_email, 'product',
    '丽江', '2027-01-08', 2, '6000-8000',
    CONCAT('[source=tour_detail id=', t.id, ']\n冬季去丽江玉龙雪山大索道票好抢吗？同行人第一次上4500米海拔，行程节奏会不会太赶？'),
    2,
    '您好！1月丽江晴天率高，正是观赏日照金山与雪山全景的好时节。确认订单后我们会提前锁定玉龙雪山冰川公园大索道名额；行程采用前两天古城与束河低海拔适应、第三天登雪山的阶梯节奏，并随团配备防寒羽绒服与医用氧气瓶。',
    '2026-11-18 15:10:00', @advisor_id,
    '2026-11-18 14:22:00', '2026-11-18 15:10:00'
FROM `user` u
JOIN `tour` t ON t.title = '丽江玉龙雪山蓝月谷6日人文游' AND t.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 4) 通用联系页 · 三亚 · 已回复(2)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20261208WYX004', u.id, @wyx_name, @wyx_phone, @wyx_email, 'custom',
    '三亚', '2027-01-22', 3, '8000-12000',
    '一家三口（两大一小）计划1月下旬去三亚避寒5天，希望全程纯玩无购物，酒店靠近亚龙湾沙滩，最好能安排一天亲子浮潜或赶海体验，麻烦顾问给个方案建议。',
    2,
    '您好！已为您匹配“三亚亚龙湾蔚蓝海岛5日纯玩游”亲子升级方案：连住4晚亚龙湾一线海景度假酒店（含儿童乐园与每日早餐），全程专车接送零购物，第3天可安排西岛浅滩亲子浮潜与专业赶海向导体验，详细行程单已同步发送至您的预留邮箱。',
    '2026-12-08 10:35:00', @advisor_id,
    '2026-12-08 09:50:00', '2026-12-08 10:35:00'
FROM `user` u
WHERE u.id = @wyx_user_id;

-- 5) 目的地详情 · 川西稻城亚丁 · 待处理(0)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20261223WYX005', u.id, @wyx_name, @wyx_phone, @wyx_email, 'custom',
    d.name, '2027-02-14', 2, '8000-10000',
    CONCAT('[source=destination_detail id=', d.id, ']\n想了解2月中旬川西稻城亚丁冬季路况和牛奶海、五色海长线徒步是否开放，如果遇到大雪封山有没有备选观景行程？'),
    0,
    NULL, NULL, NULL,
    '2026-12-23 20:10:00', '2026-12-23 20:10:00'
FROM `user` u
JOIN `destination` d ON d.name = '川西稻城亚丁' AND d.is_deleted = 0
WHERE u.id = @wyx_user_id;

-- 6) 通用联系页 · 大理/丽江 · 待处理(0)
INSERT IGNORE INTO `inquiry` (
    inquiry_no, user_id, name, phone, email, type,
    destination, travel_date, people_count, budget, content,
    status, reply_content, reply_time, replied_by,
    create_time, update_time
)
SELECT
    'INQ20261226WYX006', u.id, @wyx_name, @wyx_phone, @wyx_email, 'service',
    '大理 / 丽江', '2027-03-15', 4, '12000-18000',
    '计划明年3月中旬和几位朋友4人结伴走云南大理+丽江定制私家小团，想了解是否支持开具电子旅行服务发票，以及多订单老客户有没有联订优惠？',
    0,
    NULL, NULL, NULL,
    '2026-12-26 17:30:00', '2026-12-26 17:30:00'
FROM `user` u
WHERE u.id = @wyx_user_id;
