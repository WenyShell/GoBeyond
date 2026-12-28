-- GoBeyond 旅游网站数据库设计
-- 数据库: gobeyond
-- 字符集: utf8mb4
-- 排序规则: utf8mb4_unicode_ci

-- 创建数据库
CREATE DATABASE IF NOT EXISTS gobeyond 
    DEFAULT CHARACTER SET utf8mb4 
    DEFAULT COLLATE utf8mb4_unicode_ci;

USE gobeyond;

-- ========================================
-- 1. 用户表
-- ========================================
CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username` VARCHAR(50) NOT NULL COMMENT '用户名',
    `password` VARCHAR(255) NOT NULL COMMENT '密码(加密存储)',
    `email` VARCHAR(100) NOT NULL COMMENT '邮箱',
    `phone` VARCHAR(20) COMMENT '手机号',
    `avatar` MEDIUMTEXT COMMENT '头像URL或Base64 Data URL',
    `real_name` VARCHAR(50) COMMENT '真实姓名',
    `id_card` VARCHAR(18) COMMENT '身份证号',
    `gender` TINYINT DEFAULT 0 COMMENT '性别: 0-保密, 1-男, 2-女',
    `birthday` DATE COMMENT '生日',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0-禁用, 1-正常',
    `role` TINYINT NOT NULL DEFAULT 0 COMMENT '用户角色: 0-普通用户, 1-管理员',
    `preferences` JSON COMMENT '用户偏好设置(JSON格式)',
    `last_login_time` DATETIME COMMENT '最后登录时间',
    `last_login_ip` VARCHAR(50) COMMENT '最后登录IP',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `is_deleted` TINYINT DEFAULT 0 COMMENT '是否删除: 0-否, 1-是',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    UNIQUE KEY `uk_email` (`email`),
    UNIQUE KEY `uk_phone` (`phone`),
    INDEX `idx_status` (`status`),
    INDEX `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- ========================================
-- 2. 目的地表
-- ========================================
CREATE TABLE IF NOT EXISTS `destination` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '目的地ID',
    `name` VARCHAR(100) NOT NULL COMMENT '目的地名称',
    `description` VARCHAR(500) COMMENT '目的地描述',
    `location` VARCHAR(200) COMMENT '地理位置',
    `province` VARCHAR(50) COMMENT '省份',
    `city` VARCHAR(50) COMMENT '城市',
    `price` DECIMAL(10,2) DEFAULT 0.00 COMMENT '起始价格',
    `image` VARCHAR(500) COMMENT '封面图片URL',
    `images` JSON COMMENT '图片列表(JSON数组)',
    `rating` DECIMAL(2,1) DEFAULT 5.0 COMMENT '评分(1-5)',
    `best_time` VARCHAR(100) COMMENT '最佳旅游时间',
    `duration` VARCHAR(50) COMMENT '建议游玩时长',
    `highlights` JSON COMMENT '主要景点(JSON数组)',
    `traffic_info` TEXT COMMENT '交通信息',
    `tips` TEXT COMMENT '旅游贴士',
    `sort_order` INT DEFAULT 0 COMMENT '排序序号',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0-下架, 1-上架',
    `view_count` INT DEFAULT 0 COMMENT '浏览次数',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `is_deleted` TINYINT DEFAULT 0 COMMENT '是否删除: 0-否, 1-是',
    PRIMARY KEY (`id`),
    INDEX `idx_name` (`name`),
    INDEX `idx_province_city` (`province`, `city`),
    INDEX `idx_status` (`status`),
    INDEX `idx_sort_order` (`sort_order`),
    INDEX `idx_price` (`price`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='目的地表';

-- ========================================
-- 3. 标签表
-- ========================================
CREATE TABLE IF NOT EXISTS `tag` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '标签ID',
    `name` VARCHAR(50) NOT NULL COMMENT '标签名称',
    `type` VARCHAR(20) NOT NULL COMMENT '标签类型: destination-目的地, tour-旅游产品',
    `color` VARCHAR(20) DEFAULT '#409eff' COMMENT '标签颜色',
    `sort_order` INT DEFAULT 0 COMMENT '排序序号',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_name_type` (`name`, `type`),
    INDEX `idx_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='标签表';

-- ========================================
-- 4. 目的地标签关联表
-- ========================================
CREATE TABLE IF NOT EXISTS `destination_tag` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'ID',
    `destination_id` BIGINT UNSIGNED NOT NULL COMMENT '目的地ID',
    `tag_id` BIGINT UNSIGNED NOT NULL COMMENT '标签ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_destination_tag` (`destination_id`, `tag_id`),
    INDEX `idx_tag_id` (`tag_id`),
    FOREIGN KEY (`destination_id`) REFERENCES `destination`(`id`) ON DELETE CASCADE,
    FOREIGN KEY (`tag_id`) REFERENCES `tag`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='目的地标签关联表';

-- ========================================
-- 5. 旅游产品表
-- ========================================
CREATE TABLE IF NOT EXISTS `tour` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '产品ID',
    `destination_id` BIGINT UNSIGNED COMMENT '所属目的地ID',
    `title` VARCHAR(200) NOT NULL COMMENT '产品标题',
    `subtitle` VARCHAR(500) COMMENT '副标题',
    `description` TEXT COMMENT '产品描述',
    `price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '产品价格',
    `original_price` DECIMAL(10,2) DEFAULT 0.00 COMMENT '原价',
    `image` VARCHAR(500) COMMENT '封面图片URL',
    `images` JSON COMMENT '图片列表(JSON数组)',
    `duration` VARCHAR(50) COMMENT '行程时长(如: 5天4晚)',
    `duration_days` INT COMMENT '行程天数',
    `group_size` VARCHAR(20) COMMENT '团组规模(如: 2-20人)',
    `min_group_size` INT DEFAULT 1 COMMENT '最少成团人数',
    `max_group_size` INT DEFAULT 50 COMMENT '最大团组人数',
    `rating` DECIMAL(2,1) DEFAULT 5.0 COMMENT '评分(1-5)',
    `review_count` INT DEFAULT 0 COMMENT '评价数量',
    `highlights` JSON COMMENT '主要景点(JSON数组)',
    `includes` JSON COMMENT '费用包含(JSON数组)',
    `excludes` JSON COMMENT '费用不包含(JSON数组)',
    `notes` TEXT COMMENT '注意事项',
    `booking_info` TEXT COMMENT '预订须知',
    `refund_policy` TEXT COMMENT '退改政策',
    `sort_order` INT DEFAULT 0 COMMENT '排序序号',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0-下架, 1-上架, 2-售罄',
    `view_count` INT DEFAULT 0 COMMENT '浏览次数',
    `booking_count` INT DEFAULT 0 COMMENT '预订次数',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    `is_deleted` TINYINT DEFAULT 0 COMMENT '是否删除: 0-否, 1-是',
    PRIMARY KEY (`id`),
    INDEX `idx_destination_id` (`destination_id`),
    INDEX `idx_title` (`title`),
    INDEX `idx_status` (`status`),
    INDEX `idx_price` (`price`),
    INDEX `idx_sort_order` (`sort_order`),
    INDEX `idx_rating` (`rating`),
    FOREIGN KEY (`destination_id`) REFERENCES `destination`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='旅游产品表';

-- ========================================
-- 6. 产品标签关联表
-- ========================================
CREATE TABLE IF NOT EXISTS `tour_tag` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'ID',
    `tour_id` BIGINT UNSIGNED NOT NULL COMMENT '产品ID',
    `tag_id` BIGINT UNSIGNED NOT NULL COMMENT '标签ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tour_tag` (`tour_id`, `tag_id`),
    INDEX `idx_tag_id` (`tag_id`),
    FOREIGN KEY (`tour_id`) REFERENCES `tour`(`id`) ON DELETE CASCADE,
    FOREIGN KEY (`tag_id`) REFERENCES `tag`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='产品标签关联表';

-- ========================================
-- 7. 行程表
-- ========================================
CREATE TABLE IF NOT EXISTS `itinerary` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '行程ID',
    `tour_id` BIGINT UNSIGNED NOT NULL COMMENT '产品ID',
    `day_number` INT NOT NULL COMMENT '第几天',
    `title` VARCHAR(200) COMMENT '行程标题',
    `content` TEXT COMMENT '行程内容',
    `meals` JSON COMMENT '餐饮安排(JSON格式: {breakfast: true, lunch: false, dinner: true})',
    `accommodation` VARCHAR(200) COMMENT '住宿安排',
    `scenic_spots` JSON COMMENT '景点列表(JSON数组)',
    `activities` JSON COMMENT '活动安排(JSON数组)',
    `tips` TEXT COMMENT '温馨提示',
    `images` JSON COMMENT '图片列表(JSON数组)',
    `sort_order` INT DEFAULT 0 COMMENT '排序序号',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tour_day` (`tour_id`, `day_number`),
    INDEX `idx_tour_id` (`tour_id`),
    FOREIGN KEY (`tour_id`) REFERENCES `tour`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='行程表';

-- ========================================
-- 8. 订单表
-- ========================================
CREATE TABLE IF NOT EXISTS `orders` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '订单ID',
    `order_no` VARCHAR(50) NOT NULL COMMENT '订单编号',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `tour_id` BIGINT UNSIGNED NOT NULL COMMENT '产品ID',
    `tour_title` VARCHAR(200) COMMENT '产品标题(快照)',
    `tour_image` VARCHAR(500) COMMENT '产品图片(快照)',
    `departure_date` DATE NOT NULL COMMENT '出发日期',
    `return_date` DATE COMMENT '返回日期',
    `duration` VARCHAR(50) COMMENT '行程时长',
    `adult_count` INT NOT NULL DEFAULT 1 COMMENT '成人数量',
    `child_count` INT DEFAULT 0 COMMENT '儿童数量',
    `adult_price` DECIMAL(10,2) NOT NULL COMMENT '成人单价',
    `child_price` DECIMAL(10,2) DEFAULT 0.00 COMMENT '儿童单价',
    `total_amount` DECIMAL(10,2) NOT NULL COMMENT '订单总金额',
    `discount_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '优惠金额',
    `payable_amount` DECIMAL(10,2) NOT NULL COMMENT '应付金额',
    `paid_amount` DECIMAL(10,2) DEFAULT 0.00 COMMENT '已付金额',
    `contact_name` VARCHAR(50) NOT NULL COMMENT '联系人姓名',
    `contact_phone` VARCHAR(20) NOT NULL COMMENT '联系人电话',
    `contact_email` VARCHAR(100) COMMENT '联系人邮箱',
    `contact_wechat` VARCHAR(50) COMMENT '联系人微信',
    `remark` VARCHAR(500) COMMENT '订单备注',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '订单状态: 0-待付款, 1-已付款, 2-已确认, 3-进行中, 4-已完成, 5-已取消, 6-退款中, 7-已退款',
    `pay_status` TINYINT DEFAULT 0 COMMENT '支付状态: 0-未支付, 1-部分支付, 2-已支付',
    `pay_time` DATETIME COMMENT '支付时间',
    `pay_method` VARCHAR(20) COMMENT '支付方式: alipay-支付宝, wechat-微信支付, card-银行卡',
    `pay_trade_no` VARCHAR(100) COMMENT '第三方支付流水号',
    `confirm_time` DATETIME COMMENT '确认时间',
    `cancel_time` DATETIME COMMENT '取消时间',
    `cancel_reason` VARCHAR(500) COMMENT '取消原因',
    `finish_time` DATETIME COMMENT '完成时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    INDEX `idx_user_id` (`user_id`),
    INDEX `idx_tour_id` (`tour_id`),
    INDEX `idx_status` (`status`),
    INDEX `idx_pay_status` (`pay_status`),
    INDEX `idx_departure_date` (`departure_date`),
    INDEX `idx_create_time` (`create_time`),
    FOREIGN KEY (`user_id`) REFERENCES `user`(`id`),
    FOREIGN KEY (`tour_id`) REFERENCES `tour`(`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='订单表';

-- ========================================
-- 9. 出游人表
-- ========================================
CREATE TABLE IF NOT EXISTS `traveler` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'ID',
    `order_id` BIGINT UNSIGNED NOT NULL COMMENT '订单ID',
    `name` VARCHAR(50) NOT NULL COMMENT '姓名',
    `type` TINYINT NOT NULL COMMENT '类型: 1-成人, 2-儿童',
    `gender` TINYINT COMMENT '性别: 0-保密, 1-男, 2-女',
    `birthday` DATE COMMENT '出生日期',
    `id_card` VARCHAR(18) COMMENT '身份证号',
    `phone` VARCHAR(20) COMMENT '手机号',
    `is_primary` TINYINT DEFAULT 0 COMMENT '是否主联系人: 0-否, 1-是',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    INDEX `idx_order_id` (`order_id`),
    FOREIGN KEY (`order_id`) REFERENCES `orders`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='出游人表';

-- ========================================
-- 10. 咨询表
-- ========================================
CREATE TABLE IF NOT EXISTS `inquiry` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '咨询ID',
    `inquiry_no` VARCHAR(50) NOT NULL COMMENT '咨询编号',
    `user_id` BIGINT UNSIGNED COMMENT '用户ID(可选,游客咨询为NULL)',
    `name` VARCHAR(50) NOT NULL COMMENT '咨询人姓名',
    `phone` VARCHAR(20) NOT NULL COMMENT '联系电话',
    `email` VARCHAR(100) COMMENT '邮箱',
    `type` VARCHAR(20) NOT NULL COMMENT '咨询类型: product-产品咨询, custom-行程定制, service-售后服务, complaint-投诉建议, other-其他',
    `destination` VARCHAR(100) COMMENT '感兴趣的目的地',
    `travel_date` DATE COMMENT '预计出行时间',
    `people_count` INT DEFAULT 1 COMMENT '出行人数',
    `budget` VARCHAR(50) COMMENT '预算范围',
    `content` TEXT NOT NULL COMMENT '咨询内容',
    `status` TINYINT DEFAULT 0 COMMENT '状态: 0-待处理, 1-处理中, 2-已回复, 3-已关闭',
    `reply_content` TEXT COMMENT '回复内容',
    `reply_time` DATETIME COMMENT '回复时间',
    `replied_by` BIGINT UNSIGNED COMMENT '回复人ID',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_inquiry_no` (`inquiry_no`),
    INDEX `idx_user_id` (`user_id`),
    INDEX `idx_type` (`type`),
    INDEX `idx_status` (`status`),
    INDEX `idx_create_time` (`create_time`),
    FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='咨询表';

-- ========================================
-- 11. 轮播图表
-- ========================================
CREATE TABLE IF NOT EXISTS `banner` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '轮播图ID',
    `title` VARCHAR(200) COMMENT '标题',
    `subtitle` VARCHAR(500) COMMENT '副标题',
    `image` VARCHAR(500) NOT NULL COMMENT '图片URL',
    `link_type` VARCHAR(20) COMMENT '链接类型: tour-产品, destination-目的地, url-外部链接',
    `link_id` BIGINT UNSIGNED COMMENT '链接对象ID',
    `link_url` VARCHAR(500) COMMENT '链接URL',
    `button_text` VARCHAR(50) DEFAULT '查看详情' COMMENT '按钮文字',
    `sort_order` INT DEFAULT 0 COMMENT '排序序号',
    `status` TINYINT DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    `start_time` DATETIME COMMENT '开始时间',
    `end_time` DATETIME COMMENT '结束时间',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    INDEX `idx_sort_order` (`sort_order`),
    INDEX `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='轮播图表';

-- ========================================
-- 12. 系统配置表
-- ========================================
CREATE TABLE IF NOT EXISTS `sys_config` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '配置ID',
    `config_key` VARCHAR(100) NOT NULL COMMENT '配置键',
    `config_value` TEXT COMMENT '配置值',
    `description` VARCHAR(500) COMMENT '配置说明',
    `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_config_key` (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统配置表';

-- ========================================
-- 13. Spring AI 动态模型配置表
-- ========================================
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

-- ========================================
-- 14. 用户行为日志表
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
-- 15. 用户收藏表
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

-- ========================================
-- 初始化数据
-- ========================================

-- 插入默认标签
INSERT INTO `tag` (`name`, `type`, `color`, `sort_order`) VALUES
-- 目的地标签
('海滩', 'destination', '#409eff', 1),
('度假', 'destination', '#67c23a', 2),
('热带', 'destination', '#e6a23c', 3),
('山水', 'destination', '#409eff', 4),
('自然', 'destination', '#67c23a', 5),
('奇观', 'destination', '#f56c6c', 6),
('湖泊', 'destination', '#409eff', 7),
('秋天', 'destination', '#e6a23c', 8),
('漓江', 'destination', '#409eff', 9),
('古镇', 'destination', '#909399', 10),
('古城', 'destination', '#909399', 11),
('民族文化', 'destination', '#67c23a', 12),
('雪山', 'destination', '#409eff', 13),
('高原', 'destination', '#67c23a', 14),
('宗教', 'destination', '#e6a23c', 15),
('文化', 'destination', '#67c23a', 16),
-- 旅游产品标签
('纯玩团', 'tour', '#67c23a', 1),
('跟团游', 'tour', '#409eff', 2),
('自由行', 'tour', '#e6a23c', 3),
('亲子游', 'tour', '#f56c6c', 4),
('蜜月游', 'tour', '#ff6b6b', 5),
('摄影游', 'tour', '#409eff', 6),
('深度游', 'tour', '#67c23a', 7);

-- 插入默认轮播图
INSERT INTO `banner` (`title`, `subtitle`, `image`, `link_type`, `link_url`, `button_text`, `sort_order`, `status`) VALUES
('探索世界，发现美好', '与我们一起开启难忘的旅程，体验不一样的风土人情', 'https://images.unsplash.com/photo-1506905925346-21bda4d32df4?w=1920&q=85', 'url', '/destinations', '立即探索', 1, 1),
('山水之间，心灵之旅', '亲近自然，放松心情，在山水间寻找内心的宁静', 'https://images.unsplash.com/photo-1469854523086-cc02fe5d8800?w=1920&q=85', 'url', '/tours', '查看详情', 2, 1),
('文化之旅，深度体验', '深入了解当地文化，体验不一样的民俗风情', 'https://images.unsplash.com/photo-1501785888041-af3ef285b470?w=1920&q=85', 'url', '/about', '开始旅程', 3, 1),
('海岛度假，阳光沙滩', '在碧海蓝天间享受悠闲假期，体验热带风情', 'https://images.unsplash.com/photo-1506929562872-bb421503ef21?w=1920&q=85', 'destination', '1', '查看海岛', 4, 1),
('古镇漫步，岁月静好', '走进千年古镇，感受历史文化的深厚底蕴', 'https://images.unsplash.com/photo-1476514525535-07fb3b4ae5f1?w=1920&q=85', 'destination', '5', '探索古镇', 5, 1);

-- 插入系统配置
INSERT INTO `sys_config` (`config_key`, `config_value`, `description`) VALUES
('company.name', 'GoBeyond去远方', '公司名称'),
('company.logo', '/images/logo.svg', '公司Logo'),
('company.address', '北京市朝阳区xxx街道xxx大厦15层', '公司地址'),
('company.phone', '400-123-4567', '客服电话'),
('company.email', 'info@gobeyond.com', '公司邮箱'),
('company.about', 'GoBeyond-去远方是一家专业的旅游服务机构，致力于为客户提供最优质的旅游体验。我们拥有丰富的旅游资源和专业的服务团队，为您打造难忘的旅行回忆。', '公司简介'),
('company.working_hours', '周一至周日 9:00-21:00', '工作时间'),
('company.postal_code', '100020', '邮政编码');

-- 插入示例目的地数据
INSERT INTO `destination` (`name`, `description`, `location`, `province`, `city`, `price`, `image`, `rating`, `best_time`, `duration`, `highlights`, `status`, `sort_order`) VALUES
('三亚', '热带天堂，碧海蓝天', '海南省三亚市', '海南省', '三亚市', 2999, 'https://images.unsplash.com/photo-1559628233-100c798642d4?w=800&q=80', 4.8, '11月-次年4月', '5天4晚', '["天涯海角", "亚龙湾", "南山寺"]', 1, 1),
('张家界', '奇峰异石，自然奇观', '湖南省张家界市', '湖南省', '张家界市', 3599, 'https://images.unsplash.com/photo-1508804185872-d7badad00f7d?w=800&q=80', 4.6, '4月-10月', '7天6晚', '["天门山", "黄龙洞", "金鞭溪"]', 1, 2),
('九寨沟', '人间仙境，五彩斑斓', '四川省阿坝州', '四川省', '阿坝州', 4299, 'https://images.unsplash.com/photo-1564507592333-c60657eea523?w=800&q=80', 4.9, '9月-11月', '4天3晚', '["五花海", "长海", "诺日朗瀑布"]', 1, 3),
('桂林', '山水甲天下，诗画江南', '广西壮族自治区桂林市', '广西壮族自治区', '桂林市', 2799, 'https://images.unsplash.com/photo-1537531383496-f4749b8032cf?w=800&q=80', 4.7, '4月-10月', '5天4晚', '["漓江", "阳朔西街", "象鼻山"]', 1, 4),
('丽江', '古城风情，纳西文化', '云南省丽江市', '云南省', '丽江市', 3399, 'https://images.unsplash.com/photo-1528164344705-47542687000d?w=800&q=80', 4.5, '全年适宜', '6天5晚', '["丽江古城", "玉龙雪山", "束河古镇"]', 1, 5),
('西藏', '雪域高原，神秘圣地', '西藏自治区', '西藏自治区', '', 5999, 'https://images.unsplash.com/photo-1518003490197-25e6ae29e145?w=800&q=80', 4.8, '5月-10月', '8天7晚', '["布达拉宫", "大昭寺", "纳木错"]', 1, 6);

-- 插入目的地标签关联
INSERT INTO `destination_tag` (`destination_id`, `tag_id`) VALUES
(1, 1), (1, 2), (1, 3),  -- 三亚: 海滩, 度假, 热带
(2, 4), (2, 5), (2, 6),  -- 张家界: 山水, 自然, 奇观
(3, 5), (3, 7), (3, 8),  -- 九寨沟: 自然, 湖泊, 秋天
(4, 4), (4, 9), (4, 10), -- 桂林: 山水, 漓江, 古镇
(5, 11), (5, 12), (5, 13), -- 丽江: 古城, 民族文化, 雪山
(6, 14), (6, 15), (6, 16); -- 西藏: 高原, 宗教, 文化

-- 插入示例旅游产品数据
INSERT INTO `tour` (`destination_id`, `title`, `description`, `price`, `image`, `duration`, `duration_days`, `group_size`, `rating`, `highlights`, `includes`, `excludes`, `status`, `sort_order`) VALUES
(1, '三亚5日游', '享受阳光沙滩，体验热带风情，包含亚龙湾、天涯海角等景点', 2999, 'https://images.unsplash.com/photo-1540206351-d6465b3ac5c1?w=600&q=80', '5天4晚', 5, '25', 4.7, '["亚龙湾", "天涯海角", "南山寺", "蜈支洲岛"]', '["住宿", "餐饮", "门票", "导游"]', '["往返大交通", "个人消费"]', 1, 1),
(2, '张家界7日游', '探索奇峰异石，感受自然魅力，深度游览张家界核心景区', 4599, 'https://images.unsplash.com/photo-1513415564515-763d91423bdd?w=600&q=80', '7天6晚', 7, '20', 4.6, '["天门山", "黄龙洞", "金鞭溪", "袁家界"]', '["住宿", "餐饮", "门票", "导游"]', '["往返大交通", "个人消费"]', 1, 2),
(3, '九寨沟4日游', '观赏五彩池，体验人间仙境，探索九寨沟的绝美风光', 3899, 'https://images.unsplash.com/photo-1433838552652-f9a46b332c40?w=600&q=80', '4天3晚', 4, '15', 4.8, '["五花海", "长海", "诺日朗瀑布"]', '["住宿", "餐饮", "门票", "导游"]', '["往返大交通", "个人消费"]', 1, 3),
(4, '桂林山水5日游', '漓江泛舟，阳朔西街，体验诗画江南的美丽风光', 3299, 'https://images.unsplash.com/photo-1537531383496-f4749b8032cf?w=600&q=80', '5天4晚', 5, '18', 4.7, '["漓江", "阳朔西街", "象鼻山"]', '["住宿", "餐饮", "门票", "导游"]', '["往返大交通", "个人消费"]', 1, 4);

-- 插入产品标签关联
INSERT INTO `tour_tag` (`tour_id`, `tag_id`) VALUES
(1, 17), (1, 18),  -- 三亚游: 纯玩团, 跟团游
(2, 17), (2, 20),  -- 张家界: 纯玩团, 亲子游
(3, 17), (3, 22),  -- 九寨沟: 纯玩团, 摄影游
(4, 17), (4, 23);  -- 桂林: 纯玩团, 深度游

-- 插入示例行程数据(三亚5日游)
INSERT INTO `itinerary` (`tour_id`, `day_number`, `title`, `content`, `meals`, `accommodation`, `scenic_spots`) VALUES
(1, 1, '抵达三亚，开启热带之旅', '抵达三亚凤凰国际机场，专车接机送往酒店。下午自由活动，可在酒店泳池放松，或前往三亚湾沙滩散步。晚上可自行前往第一市场品尝海鲜大餐。', '{"breakfast": false, "lunch": false, "dinner": false}', '三亚湾海景酒店', '["三亚湾", "第一市场"]'),
(1, 2, '亚龙湾沙滩，水上活动', '早餐后前往亚龙湾，这里拥有7公里长的银白色海滩，沙质细腻。可参加丰富的水上活动：潜水、摩托艇、香蕉船等。中午在海边餐厅享用海鲜自助。下午继续在海滩游玩或前往亚龙湾热带天堂森林公园。', '{"breakfast": true, "lunch": true, "dinner": true}', '亚龙湾度假酒店', '["亚龙湾", "亚龙湾热带天堂森林公园"]'),
(1, 3, '天涯海角，南山寺', '上午游览著名的天涯海角景区，观赏"天涯"、"海角"、"南天一柱"等巨石，感受浪漫氛围。下午前往南山寺，参观108米高的海上观音圣像，祈福平安。傍晚可在南山素食馆品尝素斋。', '{"breakfast": true, "lunch": true, "dinner": true}', '三亚湾酒店', '["天涯海角", "南山寺", "海上观音"]'),
(1, 4, '蜈支洲岛一日游', '全天游览蜈支洲岛，这是中国最美丽的海岛之一。岛上沙质细白，海水清澈见底。可参加浮潜、深潜、海钓等水上项目，或在沙滩上享受阳光。岛上还有情人桥、观日岩等景点。', '{"breakfast": true, "lunch": true, "dinner": true}', '三亚湾酒店', '["蜈支洲岛", "情人桥", "观日岩"]'),
(1, 5, '自由购物，返程', '上午自由活动，可前往免税店购买心仪商品，或采购当地特产。中午退房后，根据航班时间安排送机，结束愉快的三亚之旅。', '{"breakfast": true, "lunch": false, "dinner": false}', '无', '["三亚免税店"]');

-- 插入示例行程数据(张家界7日游)
INSERT INTO `itinerary` (`tour_id`, `day_number`, `title`, `content`, `meals`, `accommodation`, `scenic_spots`) VALUES
(2, 1, '抵达张家界', '抵达张家界荷花机场或火车站，专车接往酒店。晚上可自行游览市区，品尝当地特色美食三下锅。', '{"breakfast": false, "lunch": false, "dinner": false}', '张家界市区酒店', '["张家界市区"]'),
(2, 2, '张家界国家森林公园', '全天游览张家界国家森林公园，这是中国第一个国家森林公园。游览黄石寨、金鞭溪等核心景区，欣赏独特的石英砂岩峰林地貌。', '{"breakfast": true, "lunch": true, "dinner": true}', '武陵源景区酒店', '["黄石寨", "金鞭溪"]'),
(2, 3, '袁家界，天子山', '上午游览袁家界，这里是电影《阿凡达》哈利路亚山的取景地，观赏天下第一桥、迷魂台等景点。下午前往天子山，欣赏云海、日出、峰林等壮观景色。', '{"breakfast": true, "lunch": true, "dinner": true}', '武陵源景区酒店', '["袁家界", "天子山", "天下第一桥"]'),
(2, 4, '金鞭溪，十里画廊', '上午漫步金鞭溪，全长7.5公里，溪水清澈，两岸奇峰耸立。下午游览十里画廊，乘坐小火车欣赏沿途美景。', '{"breakfast": true, "lunch": true, "dinner": true}', '张家界市区酒店', '["十里画廊"]'),
(2, 5, '天门山玻璃栈道', '全天游览天门山国家森林公园，乘坐世界最长的观光索道。体验惊险刺激的玻璃栈道，参观天门洞，感受大自然的鬼斧神工。', '{"breakfast": true, "lunch": true, "dinner": true}', '张家界市区酒店', '["天门山", "玻璃栈道", "天门洞"]'),
(2, 6, '黄龙洞，土家风情园', '上午游览黄龙洞，这是中国最大的溶洞之一，洞内钟乳石千姿百态。下午参观土家风情园，了解土家族文化，欣赏民俗表演。', '{"breakfast": true, "lunch": true, "dinner": true}', '张家界市区酒店', '["黄龙洞", "土家风情园"]'),
(2, 7, '自由活动，返程', '上午自由活动，可购买当地特产。中午退房后，根据航班/车次时间安排送站，结束愉快的张家界之旅。', '{"breakfast": true, "lunch": false, "dinner": false}', '无', '[]');
