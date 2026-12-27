# GoBeyond 旅游网站数据库设计文档

## 数据库概述

- **数据库名**: gobeyond
- **字符集**: utf8mb4
- **排序规则**: utf8mb4_unicode_ci
- **开发语言**: Java 17 + Spring Boot 4.0.2 + Spring Data JDBC
- **数据库**: MySQL 8.0+

## 表结构说明

### 1. 用户表 (user)
存储网站用户信息，支持注册、登录、个人中心等功能。

**核心字段**:
- `username`: 用户名
- `password`: 密码(加密存储)
- `email`: 邮箱
- `phone`: 手机号
- `avatar`: 头像URL
- `preferences`: 用户偏好设置(JSON格式)
- `status`: 状态(0-禁用, 1-正常)

### 2. 目的地表 (destination)
存储旅游目的地信息。

**核心字段**:
- `name`: 目的地名称
- `description`: 描述
- `location`: 地理位置
- `province/city`: 省市
- `price`: 起始价格
- `image`: 封面图
- `rating`: 评分(1-5)
- `best_time`: 最佳旅游时间
- `highlights`: 主要景点(JSON数组)

### 3. 标签表 (tag)
存储目的地和产品的标签。

**核心字段**:
- `name`: 标签名称
- `type`: 类型(destination/tour)
- `color`: 标签颜色

### 4. 目的地标签关联表 (destination_tag)
多对多关联表。

### 5. 旅游产品表 (tour)
存储旅游线路产品信息。

**核心字段**:
- `destination_id`: 所属目的地
- `title`: 产品标题
- `description`: 产品描述
- `price/original_price`: 价格/原价
- `duration`: 行程时长(如: 5天4晚)
- `group_size`: 团组规模
- `rating`: 评分
- `highlights`: 主要景点(JSON)
- `includes/excludes`: 费用包含/不包含(JSON)

### 6. 产品标签关联表 (tour_tag)
多对多关联表。

### 7. 行程表 (itinerary)
存储旅游产品的每日行程安排。

**核心字段**:
- `tour_id`: 产品ID
- `day_number`: 第几天
- `title`: 行程标题
- `content`: 行程内容
- `meals`: 餐饮安排(JSON)
- `accommodation`: 住宿安排
- `scenic_spots`: 景点列表(JSON)

### 8. 订单表 (orders)
存储用户订单信息。

**核心字段**:
- `order_no`: 订单编号
- `user_id`: 用户ID
- `tour_id`: 产品ID
- `tour_title/image`: 产品快照
- `departure_date`: 出发日期
- `adult_count/child_count`: 成人和儿童数量
- `adult_price/child_price`: 单价
- `total_amount/payable_amount`: 总金额/应付金额
- `contact_name/phone/email`: 联系人信息
- `status`: 订单状态
- `pay_status`: 支付状态

**订单状态说明**:
- 0: 待付款
- 1: 已付款
- 2: 已确认
- 3: 进行中
- 4: 已完成
- 5: 已取消
- 6: 退款中
- 7: 已退款

### 9. 出游人表 (traveler)
存储订单中的出游人信息。

**核心字段**:
- `order_id`: 订单ID
- `name`: 姓名
- `type`: 类型(1-成人, 2-儿童)
- `gender`: 性别
- `birthday`: 出生日期
- `id_card`: 身份证号

### 10. 咨询表 (inquiry)
存储用户咨询信息。

**核心字段**:
- `inquiry_no`: 咨询编号
- `name/phone/email`: 咨询人信息
- `type`: 咨询类型
- `destination`: 感兴趣的目的地
- `travel_date`: 预计出行时间
- `people_count`: 出行人数
- `content`: 咨询内容
- `status`: 状态
- `reply_content`: 回复内容

### 11. 轮播图表 (banner)
存储首页轮播图。

**核心字段**:
- `title/subtitle`: 标题/副标题
- `image`: 图片URL
- `link_type/link_id/link_url`: 链接配置
- `button_text`: 按钮文字
- `sort_order`: 排序
- `status`: 状态
- `start_time/end_time`: 有效期

### 12. 系统配置表 (sys_config)
存储系统配置信息。

**核心字段**:
- `config_key`: 配置键
- `config_value`: 配置值
- `description`: 配置说明

## 如何使用

### 1. 创建数据库
```bash
# 登录MySQL
mysql -u root -p

# 执行SQL脚本
source /path/to/gobeyond_init.sql
```

### 2. 配置数据库连接
修改 `src/main/resources/application.properties`:
```properties
spring.datasource.url=jdbc:mysql://localhost:3306/gobeyond?useUnicode=true&characterEncoding=utf8mb4&useSSL=false&serverTimezone=Asia/Shanghai
spring.datasource.username=你的用户名
spring.datasource.password=你的密码
```

### 3. 启动应用
```bash
./mvnw spring-boot:run
```

## API接口规划

### 目的地模块
- `GET /api/destinations` - 获取目的地列表
- `GET /api/destinations/{id}` - 获取目的地详情
- `GET /api/destinations/search?keyword=` - 搜索目的地
- `GET /api/destinations/{id}/tags` - 获取目的地标签

### 旅游产品模块
- `GET /api/tours` - 获取产品列表
- `GET /api/tours/{id}` - 获取产品详情
- `GET /api/tours/{id}/itinerary` - 获取行程
- `GET /api/tours/search?keyword=` - 搜索产品

### 用户模块
- `POST /api/users/register` - 用户注册
- `POST /api/users/login` - 用户登录
- `GET /api/users/profile` - 获取用户信息
- `PUT /api/users/profile` - 更新用户信息

### 订单模块
- `POST /api/orders` - 创建订单
- `GET /api/orders` - 获取订单列表
- `GET /api/orders/{id}` - 获取订单详情
- `PUT /api/orders/{id}/cancel` - 取消订单

### 咨询模块
- `POST /api/inquiries` - 提交咨询
- `GET /api/inquiries` - 获取咨询列表(管理员)
- `PUT /api/inquiries/{id}/reply` - 回复咨询

### 轮播图模块
- `GET /api/banners` - 获取轮播图列表

### 系统配置模块
- `GET /api/config/{key}` - 获取配置

## 数据初始化说明

SQL脚本中已包含以下初始化数据:
1. **默认标签**: 目的地标签(海滩、山水、文化等)和产品标签(纯玩团、亲子游等)
2. **轮播图**: 5张首页轮播图
3. **系统配置**: 公司信息、联系方式等
4. **示例目的地**: 三亚、张家界、九寨沟、桂林、丽江、西藏
5. **示例产品**: 三亚5日游、张家界7日游、九寨沟4日游、桂林山水5日游
6. **示例行程**: 三亚5日游和张家界7日游的详细行程安排

## 注意事项

1. **密码加密**: 生产环境中用户密码应该使用BCrypt等加密方式存储
2. **图片存储**: 实际项目中建议使用对象存储服务(如阿里云OSS)存储图片
3. **支付集成**: 订单支付需要集成第三方支付(支付宝、微信支付)
4. **权限控制**: 需要添加Spring Security进行权限控制
5. **数据备份**: 定期备份数据库数据

## 扩展建议

1. **添加评论系统**: 用户可以对产品进行评价
2. **添加收藏功能**: 用户可以收藏感兴趣的目的地和产品
3. **添加消息通知**: 订单状态变更时发送通知
4. **添加数据统计**: 统计分析订单、用户等数据
5. **添加缓存**: 使用Redis缓存热点数据
