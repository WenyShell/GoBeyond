# 图片占位符说明

由于这是开发环境，以下图片需要您添加真实的图片文件：

## 轮播图 (1920x600)
- `/public/images/banner/banner1.jpg` - 首页轮播图1
- `/public/images/banner/banner2.jpg` - 首页轮播图2  
- `/public/images/banner/banner3.jpg` - 首页轮播图3

## 目的地图片 (800x600)
- `/public/images/destinations/sanya.jpg` - 三亚
- `/public/images/destinations/zhangjiajie.jpg` - 张家界
- `/public/images/destinations/jiuzhaigou.jpg` - 九寨沟
- `/public/images/destinations/guilin.jpg` - 桂林
- `/public/images/destinations/lijiang.jpg` - 丽江
- `/public/images/destinations/tibet.jpg` - 西藏

## 旅游产品图片 (600x400)
- `/public/images/tours/tour_sanya.jpg` - 三亚5日游
- `/public/images/tours/tour_zhangjiajie.jpg` - 张家界7日游
- `/public/images/tours/tour_jiuzhaigou.jpg` - 九寨沟4日游
- `/public/images/tours/tour_guilin.jpg` - 桂林山水5日游

## 关于我们图片
- `/public/images/about/company.jpg` - 公司介绍图片
- `/public/images/team/` - 团队成员头像

## Logo图片
- `/public/images/logo/logo.png` - 公司Logo

## 临时解决方案

在添加真实图片之前，可以使用以下HTML生成器创建占位图片：

### 在线工具
1. https://placehold.co/ - 生成占位图片
2. https://via.placeholder.com/ - 经典占位图片服务
3. https://placeholder.com/ - 简单的占位图片

### 本地生成
您可以使用以下方法快速生成占位图片：

```bash
# 使用ImageMagick（如果已安装）
convert -size 1920x600 xc:#667eea /public/images/banner/banner1.jpg
convert -size 800x600 xc:#764ba2 /public/images/destinations/sanya.jpg
convert -size 600x400 xc:#409eff /public/images/tours/tour_sanya.jpg
```

## 图片命名规范

- 使用小写字母和下划线
- 使用描述性名称
- 包含中文拼音或英文描述
- 示例：`sanya_beach.jpg`, `zhangjiajie_mountains.jpg`

## 图片优化建议

1. **压缩图片**: 使用TinyPNG或ImageOptim压缩
2. **格式选择**: 
   - 照片使用JPEG/WebP
   - 图标使用PNG/SVG
3. **尺寸规范**:
   - Banner: 1920x600px
   - 产品图片: 600x400px
   - 目的地图片: 800x600px
   - 头像: 200x200px

## 快速开始

如果只是想快速测试，可以复制任何jpg/png文件并重命名为上述文件名，放在对应的目录下。