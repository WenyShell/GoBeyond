-- =====================================================================
-- GoBeyond 旧库可重入增量迁移脚本 (MySQL 8.0+)
-- 脚本名称: 20261226_01_add_user_role_idempotent.sql
-- 适用场景: 为未包含 user.role 列的旧库补齐 role 列，并安全回填 NULL 值为普通用户(0)
-- 幂等保证:
--   1. 通过 information_schema.COLUMNS + 动态 SQL 判断列是否存在，可反复重复执行 0 报错；
--   2. 绝不删除或重建存量表，绝不修改或覆盖已有管理员(role=1)、普通用户(role=0)及任何业务记录；
--   3. 使用 DATABASE() 绑定当前选中数据库，调用时请指定目标库，例如:
--      /usr/local/mysql/bin/mysql -h 127.0.0.1 -P 13307 -u root <db_name> < database/migrations/20261226_01_add_user_role_idempotent.sql
-- =====================================================================

-- 1. 条件补齐 user.role 列（与 User.role Integer 及业务语义 0-普通用户, 1-管理员 一致）
SET @user_role_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user'
      AND COLUMN_NAME = 'role'
);

SET @add_user_role_sql := IF(
    @user_role_exists = 0,
    'ALTER TABLE `user` ADD COLUMN `role` TINYINT NOT NULL DEFAULT 0 COMMENT ''用户角色: 0-普通用户, 1-管理员'' AFTER `status`',
    'SELECT ''[idempotent] column user.role already exists, skipped'' AS migration_status'
);

PREPARE stmt_add_user_role FROM @add_user_role_sql;
EXECUTE stmt_add_user_role;
DEALLOCATE PREPARE stmt_add_user_role;

-- 2. 仅兜底回填历史上允许为 NULL 的空角色行（不覆盖已有 role=0 或 role=1 记录，兼容 SQL_SAFE_UPDATES）
UPDATE `user`
SET `role` = 0
WHERE `id` > 0
  AND `role` IS NULL;
