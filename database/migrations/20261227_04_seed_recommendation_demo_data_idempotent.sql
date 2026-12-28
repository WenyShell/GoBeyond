-- =====================================================================
-- GoBeyond 混合推荐演示数据可重入种子脚本 (MySQL 8.0+)
-- 脚本名称: 20261227_04_seed_recommendation_demo_data_idempotent.sql
-- 适用场景: 为本地存量用户与访客写入合理、可重入的收藏与行为日志样本，
--          结合存量 orders / inquiry 数据，使系统启动即具备真实的
--          Content-Based + Item-CF 混合推荐与相似线路/目的地演示效果。
-- 幂等保证:
--   1. user_favorite 使用 INSERT IGNORE（依赖 uk_user_target 唯一索引）；
--   2. user_behavior_log 在 metadata 中携带唯一 seedKey，通过 NOT EXISTS 防重；
--   3. 全部基于动态查询的存量 user / tour / destination ID 写入，严禁覆盖已有业务数据。
-- =====================================================================

USE gobeyond;
SET NAMES utf8mb4;

-- 动态定位存量演示账号（不硬编码具体自增 ID，不存在时静默跳过）
SET @u_wyx12345 := (SELECT id FROM `user` WHERE username = 'wyx12345' AND is_deleted = 0 LIMIT 1);
SET @u_wyx      := (SELECT id FROM `user` WHERE username = 'wyx' AND is_deleted = 0 LIMIT 1);
SET @u_wyx123   := (SELECT id FROM `user` WHERE username = 'wyx123' AND is_deleted = 0 LIMIT 1);
SET @u_admin    := (SELECT id FROM `user` WHERE username = 'admin' AND is_deleted = 0 LIMIT 1);
SET @u_first    := (SELECT id FROM `user` WHERE is_deleted = 0 AND id NOT IN (
                        COALESCE(@u_wyx12345, 0), COALESCE(@u_wyx, 0), COALESCE(@u_wyx123, 0), COALESCE(@u_admin, 0)
                    ) ORDER BY id ASC LIMIT 1);

-- ========================================
-- 1. 幂等写入演示收藏数据 (user_favorite)
--    说明：多用户在不同主题簇（高原摄影/轻徒步、滇西北慢游、海岛亲子）上形成自然共现
-- ========================================

-- wyx12345：偏爱川西雪山徒步与高原自然风光
INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx12345, 'tour', t.id, '2026-12-20 20:15:00'
FROM `tour` t WHERE @u_wyx12345 IS NOT NULL AND t.id = 10 AND t.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx12345, 'tour', t.id, '2026-12-22 21:10:00'
FROM `tour` t WHERE @u_wyx12345 IS NOT NULL AND t.id = 14 AND t.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx12345, 'tour', t.id, '2026-12-23 19:40:00'
FROM `tour` t WHERE @u_wyx12345 IS NOT NULL AND t.id = 3 AND t.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx12345, 'destination', d.id, '2026-12-21 18:20:00'
FROM `destination` d WHERE @u_wyx12345 IS NOT NULL AND d.id = 10 AND d.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx12345, 'destination', d.id, '2026-12-24 09:30:00'
FROM `destination` d WHERE @u_wyx12345 IS NOT NULL AND d.id = 8 AND d.is_deleted = 0;

-- wyx：高原/雪山/摄影爱好者（与 wyx12345 在 3/8/10/14 形成共现，并延展至西藏 11）
INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx, 'tour', t.id, '2026-12-12 14:10:00'
FROM `tour` t WHERE @u_wyx IS NOT NULL AND t.id IN (3, 8, 10, 11, 14) AND t.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx, 'destination', d.id, '2026-12-12 14:25:00'
FROM `destination` d WHERE @u_wyx IS NOT NULL AND d.id IN (6, 8, 10) AND d.is_deleted = 0;

-- wyx123：滇西北慢生活 + 桂林山水爱好者（6/7/13/4/14 形成共现）
INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx123, 'tour', t.id, '2026-12-15 16:05:00'
FROM `tour` t WHERE @u_wyx123 IS NOT NULL AND t.id IN (4, 6, 7, 13, 14) AND t.is_deleted = 0;

INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_wyx123, 'destination', d.id, '2026-12-15 16:20:00'
FROM `destination` d WHERE @u_wyx123 IS NOT NULL AND d.id IN (5, 7) AND d.is_deleted = 0;

-- admin：海岛度假 + 亲子水乡爱好者（1/5/9/12/4 形成共现）
INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_admin, 'tour', t.id, '2026-12-18 11:30:00'
FROM `tour` t WHERE @u_admin IS NOT NULL AND t.id IN (1, 4, 5, 9, 12) AND t.is_deleted = 0;

-- 另一存量用户（若存在）：补充高原深度与奇峰摄影共现（2/3/8/10/11）
INSERT IGNORE INTO `user_favorite` (`user_id`, `target_type`, `target_id`, `create_time`)
SELECT @u_first, 'tour', t.id, '2026-12-16 10:00:00'
FROM `tour` t WHERE @u_first IS NOT NULL AND t.id IN (2, 3, 8, 10, 11) AND t.is_deleted = 0;


-- ========================================
-- 2. 幂等写入演示行为日志 (user_behavior_log)
--    通过 metadata.seedKey 保证可重入幂等，不产生重复日志
-- ========================================

-- wyx12345 近期浏览、推荐点击、对比与搜索行为
INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx12345, NULL, 'tour', 10, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx5_view_10'), '2026-12-23 19:12:00'
FROM DUAL
WHERE @u_wyx12345 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 10 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx5_view_10');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx12345, NULL, 'tour', 14, 'click_rec', 'home', 1.20,
       JSON_OBJECT('seedKey', 'rec_seed_wyx5_click_14'), '2026-12-24 10:20:00'
FROM DUAL
WHERE @u_wyx12345 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 14 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx5_click_14');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx12345, NULL, 'tour', 11, 'compare', 'tours', 2.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx5_cmp_11', 'compareWith', 10), '2026-12-25 15:40:00'
FROM DUAL
WHERE @u_wyx12345 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 11 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx5_cmp_11');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx12345, NULL, 'search', 0, 'search', 'tours', 1.50,
       JSON_OBJECT('seedKey', 'rec_seed_wyx5_search_01', 'keyword', '雪山轻徒步'), '2026-12-25 15:18:00'
FROM DUAL
WHERE @u_wyx12345 IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx5_search_01');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx12345, NULL, 'tour', 13, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx5_view_13'), '2026-12-26 11:05:00'
FROM DUAL
WHERE @u_wyx12345 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 13 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx5_view_13');

-- wyx 的浏览与对比行为（增强 3/8/10/11/14 协同过滤共现）
INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx, NULL, 'tour', 11, 'compare', 'tours', 2.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx_cmp_11'), '2026-12-14 09:30:00'
FROM DUAL
WHERE @u_wyx IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 11 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx_cmp_11');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx, NULL, 'tour', 2, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx_view_2'), '2026-12-19 20:00:00'
FROM DUAL
WHERE @u_wyx IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 2 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx_view_2');

-- wyx123 的浏览与点击行为（增强滇西北 + 桂林山水共现）
INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx123, NULL, 'tour', 13, 'click_rec', 'home', 1.20,
       JSON_OBJECT('seedKey', 'rec_seed_wyx123_click_13'), '2026-12-20 14:40:00'
FROM DUAL
WHERE @u_wyx123 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 13 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx123_click_13');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_wyx123, NULL, 'tour', 12, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_wyx123_view_12'), '2026-12-21 17:15:00'
FROM DUAL
WHERE @u_wyx123 IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 12 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_wyx123_view_12');

-- admin 的海岛/亲子浏览与对比行为（增强 1/5/9/12 共现）
INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_admin, NULL, 'tour', 5, 'compare', 'tours', 2.00,
       JSON_OBJECT('seedKey', 'rec_seed_admin_cmp_5'), '2026-12-22 10:15:00'
FROM DUAL
WHERE @u_admin IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 5 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_admin_cmp_5');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT @u_admin, NULL, 'tour', 9, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_admin_view_9'), '2026-12-23 13:25:00'
FROM DUAL
WHERE @u_admin IS NOT NULL
  AND EXISTS (SELECT 1 FROM `tour` WHERE id = 9 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_admin_view_9');

-- 匿名演示访客会话（用于增强协同过滤图谱密度 & 演示会话级冷启动升级）
INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-plateau-01', 'tour', 10, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_vis1_view_10'), '2026-12-24 19:00:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 10 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis1_view_10');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-plateau-01', 'tour', 14, 'click_rec', 'tour_detail', 1.20,
       JSON_OBJECT('seedKey', 'rec_seed_vis1_click_14'), '2026-12-24 19:10:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 14 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis1_click_14');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-plateau-01', 'tour', 11, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_vis1_view_11'), '2026-12-24 19:22:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 11 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis1_view_11');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-island-02', 'tour', 1, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_vis2_view_1'), '2026-12-25 10:00:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 1 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis2_view_1');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-island-02', 'tour', 5, 'compare', 'tours', 2.00,
       JSON_OBJECT('seedKey', 'rec_seed_vis2_cmp_5'), '2026-12-25 10:12:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 5 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis2_cmp_5');

INSERT INTO `user_behavior_log` (`user_id`, `visitor_id`, `target_type`, `target_id`, `action_type`, `source_scene`, `weight`, `metadata`, `create_time`)
SELECT NULL, 'demo-visitor-island-02', 'tour', 12, 'view', 'tour_detail', 1.00,
       JSON_OBJECT('seedKey', 'rec_seed_vis2_view_12'), '2026-12-25 10:25:00'
FROM DUAL
WHERE EXISTS (SELECT 1 FROM `tour` WHERE id = 12 AND is_deleted = 0)
  AND NOT EXISTS (SELECT 1 FROM `user_behavior_log` WHERE JSON_UNQUOTE(JSON_EXTRACT(`metadata`, '$.seedKey')) = 'rec_seed_vis2_view_12');
