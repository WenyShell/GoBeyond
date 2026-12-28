-- =====================================================================
-- GoBeyond 可重入增量迁移脚本 (MySQL 8.0+)
-- 脚本名称: 20261227_03_add_recommendation_tables_idempotent.sql
-- 适用场景: 新增混合推荐系统所需的用户行为日志表 (user_behavior_log)
--          与用户收藏表 (user_favorite)。
-- 幂等保证:
--   1. 使用 CREATE TABLE IF NOT EXISTS，重复执行 0 报错、不破坏现有表与数据；
--   2. 统一采用 InnoDB / utf8mb4 / utf8mb4_unicode_ci；
--   3. 索引覆盖 user_id、visitor_id、target_type/target_id/action_type 等高频查询路径。
-- =====================================================================

USE gobeyond;
SET NAMES utf8mb4;

-- ========================================
-- 1. 用户行为日志表
-- ========================================
CREATE TABLE IF NOT EXISTS `user_behavior_log` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT UNSIGNED NULL COMMENT '用户ID（匿名游客为NULL）',
    `visitor_id` VARCHAR(64) NULL COMMENT '匿名访客标识（X-Visitor-Id）',
    `target_type` VARCHAR(20) NOT NULL COMMENT '目标类型: tour-旅游线路, destination-目的地, search-搜索事件',
    `target_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '目标对象ID（search等无具体主体时为0）',
    `action_type` VARCHAR(24) NOT NULL COMMENT '行为类型: view/click_rec/search/compare/favorite/unfavorite/inquiry/order',
    `source_scene` VARCHAR(32) NULL COMMENT '来源场景: home/tours/tour_detail/destination_detail/ai/favorites',
    `weight` DECIMAL(4,2) NOT NULL DEFAULT 1.00 COMMENT '行为基础权重',
    `metadata` JSON NULL COMMENT '扩展元数据(JSON格式)',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '行为发生时间',
    PRIMARY KEY (`id`),
    INDEX `idx_user_time` (`user_id`, `create_time`),
    INDEX `idx_visitor_time` (`visitor_id`, `create_time`),
    INDEX `idx_target_action` (`target_type`, `target_id`, `action_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户行为日志表';

-- ========================================
-- 2. 用户收藏表
-- ========================================
CREATE TABLE IF NOT EXISTS `user_favorite` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `target_type` VARCHAR(20) NOT NULL COMMENT '收藏目标类型: tour-旅游线路, destination-目的地',
    `target_id` BIGINT UNSIGNED NOT NULL COMMENT '收藏目标ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_target` (`user_id`, `target_type`, `target_id`),
    INDEX `idx_user_type_time` (`user_id`, `target_type`, `create_time`),
    INDEX `idx_target` (`target_type`, `target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户收藏表';
