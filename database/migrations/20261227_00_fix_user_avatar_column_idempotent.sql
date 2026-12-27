-- =====================================================================
-- GoBeyond 可重入增量迁移脚本 (MySQL 8.0+)
-- 脚本名称: 20261227_00_fix_user_avatar_column_idempotent.sql
-- 适用场景: 将 user.avatar 从 VARCHAR(500) 安全扩展为 MEDIUMTEXT，
--          彻底解决上传本地头像(Base64 Data URL，最大 2MB 约 2.73M 字符)
--          或超长签名外链 URL 时触发 Data too long for column 'avatar' 的问题
-- 幂等保证:
--   1. 通过 information_schema.COLUMNS 判断列当前 DATA_TYPE，已为 mediumtext/longtext 时跳过；
--   2. 仅扩展列容量，绝不清空或破坏任何已有用户数据；
--   3. 使用 DATABASE() 绑定当前选中数据库，例如:
--      /usr/local/mysql/bin/mysql -h 127.0.0.1 -P 3306 -u root -p gobeyond < database/migrations/20261227_00_fix_user_avatar_column_idempotent.sql
-- =====================================================================

SET @avatar_needs_alter := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user'
      AND COLUMN_NAME = 'avatar'
      AND LOWER(DATA_TYPE) NOT IN ('mediumtext', 'longtext')
);

SET @alter_user_avatar_sql := IF(
    @avatar_needs_alter > 0,
    'ALTER TABLE `user` MODIFY COLUMN `avatar` MEDIUMTEXT COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT ''头像URL或Base64 Data URL''',
    'SELECT ''[idempotent] column user.avatar is already MEDIUMTEXT/LONGTEXT, skipped'' AS migration_status'
);

PREPARE stmt_alter_user_avatar FROM @alter_user_avatar_sql;
EXECUTE stmt_alter_user_avatar;
DEALLOCATE PREPARE stmt_alter_user_avatar;
