-- 用户表结构（如果需要调整）
-- 添加role字段
ALTER TABLE user ADD COLUMN role INT DEFAULT 0 COMMENT '用户角色：0-普通用户，1-管理员';

-- 创建索引提高查询性能
CREATE INDEX idx_username ON user(username);
CREATE INDEX idx_email ON user(email);
CREATE INDEX idx_phone ON user(phone);
CREATE INDEX idx_status ON user(status);

-- 示例：创建管理员账户（密码为 admin123，已加密）
INSERT INTO user (username, password, email, real_name, role, status, create_time) 
VALUES ('admin', '$2a$10$N.zmdr9k7uOCQb376NoWeB8wdCJYYn5TLKGYFY4yZpxQ3n8XhkC', 'admin@gobeyond.com', '系统管理员', 1, 1, NOW());