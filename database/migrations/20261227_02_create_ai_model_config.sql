-- =====================================================================
-- GoBeyond 可重入增量迁移脚本 (MySQL 8.0+)
-- 脚本名称: 20261227_02_create_ai_model_config.sql
-- 适用场景: 创建 Spring AI 智能旅行助理动态模型配置表 ai_model_config，
--          支持用户在前端动态切换/热更新外部 OpenAI 兼容模型配置并持久化。
-- 幂等保证:
--   1. 使用 CREATE TABLE IF NOT EXISTS，重复执行安全幂等；
--   2. 不影响任何已有业务表与业务数据；
--   3. 执行示例:
--      /usr/local/mysql/bin/mysql -h 127.0.0.1 -P 3306 -u root -p gobeyond < database/migrations/20261227_02_create_ai_model_config.sql
-- =====================================================================

CREATE TABLE IF NOT EXISTS `ai_model_config` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `config_key` VARCHAR(64) NOT NULL COMMENT '配置唯一标识（如 default）',
    `provider` VARCHAR(64) NOT NULL DEFAULT 'deepseek' COMMENT '模型服务商标识（deepseek/dashscope/openai/zhipu/moonshot/custom）',
    `base_url` VARCHAR(500) NOT NULL COMMENT 'OpenAI 兼容协议 Base URL',
    `api_key` VARCHAR(512) DEFAULT '' COMMENT '外部大模型 API Key',
    `model` VARCHAR(128) NOT NULL COMMENT '模型名称',
    `temperature` DECIMAL(3,2) NOT NULL DEFAULT 0.70 COMMENT '采样温度 (0.00-2.00)',
    `max_tokens` INT NOT NULL DEFAULT 2048 COMMENT '最大生成 Token 数',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ai_model_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Spring AI 动态模型配置表';
