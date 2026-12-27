// 静态数据 - 目的地信息
export const destinations = [
  {
    id: 1,
    name: '三亚',
    description: '热带天堂，碧海蓝天',
    price: 2999,
    image: 'https://images.unsplash.com/photo-1559628233-100c798642d4?w=800&q=80',
    location: '海南省三亚市',
    rating: 4.8,
    tags: ['海滩', '度假', '热带'],
    highlights: ['天涯海角', '亚龙湾', '南山寺'],
    bestTime: '11月-次年4月',
    duration: '5天4晚'
  },
  {
    id: 2,
    name: '张家界',
    description: '奇峰异石，自然奇观',
    price: 3599,
    image: 'https://images.unsplash.com/photo-1508804185872-d7badad00f7d?w=800&q=80',
    location: '湖南省张家界市',
    rating: 4.6,
    tags: ['山水', '自然', '奇观'],
    highlights: ['天门山', '黄龙洞', '金鞭溪'],
    bestTime: '4月-10月',
    duration: '7天6晚'
  },
  {
    id: 3,
    name: '九寨沟',
    description: '人间仙境，五彩斑斓',
    price: 4299,
    image: 'https://images.unsplash.com/photo-1564507592333-c60657eea523?w=800&q=80',
    location: '四川省阿坝州',
    rating: 4.9,
    tags: ['自然', '湖泊', '秋天'],
    highlights: ['五花海', '长海', '诺日朗瀑布'],
    bestTime: '9月-11月',
    duration: '4天3晚'
  },
  {
    id: 4,
    name: '桂林',
    description: '山水甲天下，诗画江南',
    price: 2799,
    image: 'https://images.unsplash.com/photo-1537531383496-f4749b8032cf?w=800&q=80',
    location: '广西壮族自治区桂林市',
    rating: 4.7,
    tags: ['山水', '漓江', '古镇'],
    highlights: ['漓江', '阳朔西街', '象鼻山'],
    bestTime: '4月-10月',
    duration: '5天4晚'
  },
  {
    id: 5,
    name: '丽江',
    description: '古城风情，纳西文化',
    price: 3399,
    image: 'https://images.unsplash.com/photo-1528164344705-47542687000d?w=800&q=80',
    location: '云南省丽江市',
    rating: 4.5,
    tags: ['古城', '民族文化', '雪山'],
    highlights: ['丽江古城', '玉龙雪山', '束河古镇'],
    bestTime: '全年适宜',
    duration: '6天5晚'
  },
  {
    id: 6,
    name: '西藏',
    description: '雪域高原，神秘圣地',
    price: 5999,
    image: 'https://images.unsplash.com/photo-1580060839134-75a5edca2e99?w=800&q=80',
    location: '西藏自治区',
    rating: 4.8,
    tags: ['高原', '宗教', '文化'],
    highlights: ['布达拉宫', '大昭寺', '纳木错'],
    bestTime: '5月-10月',
    duration: '8天7晚'
  }
]

// 静态数据 - 旅游产品
export const tours = [
  {
    id: 1,
    title: '三亚5日游',
    description: '享受阳光沙滩，体验热带风情，包含亚龙湾、天涯海角等景点',
    price: 2999,
    image: 'https://images.unsplash.com/photo-1540206351-d6465b3ac5c1?w=600&q=80',
    duration: '5天4晚',
    groupSize: '25',
    rating: 4.7,
    tags: ['海滩', '度假', '热带'],
    highlights: ['亚龙湾', '天涯海角', '南山寺', '蜈支洲岛'],
    includes: ['住宿', '餐饮', '门票', '导游'],
    excludes: ['往返大交通', '个人消费'],
    itinerary: [
      { day: '第一天', content: '抵达三亚，入住酒店，自由活动' },
      { day: '第二天', content: '亚龙湾沙滩，水上活动' },
      { day: '第三天', content: '天涯海角，南山寺' },
      { day: '第四天', content: '蜈支洲岛一日游' },
      { day: '第五天', content: '自由购物，返程' }
    ]
  },
  {
    id: 2,
    title: '张家界7日游',
    description: '探索奇峰异石，感受自然魅力，深度游览张家界核心景区',
    price: 4599,
    image: 'https://images.unsplash.com/photo-1513415564515-763d91423bdd?w=600&q=80',
    duration: '7天6晚',
    groupSize: '20',
    rating: 4.6,
    tags: ['山水', '自然', '奇观'],
    highlights: ['天门山', '黄龙洞', '金鞭溪', '袁家界'],
    includes: ['住宿', '餐饮', '门票', '导游'],
    excludes: ['往返大交通', '个人消费'],
    itinerary: [
      { day: '第一天', content: '抵达张家界，入住酒店' },
      { day: '第二天', content: '张家界国家森林公园' },
      { day: '第三天', content: '袁家界，天子山' },
      { day: '第四天', content: '金鞭溪，十里画廊' },
      { day: '第五天', content: '天门山玻璃栈道' },
      { day: '第六天', content: '黄龙洞，土家风情园' },
      { day: '第七天', content: '自由活动，返程' }
    ]
  },
  {
    id: 3,
    title: '九寨沟4日游',
    description: '观赏五彩池，体验人间仙境，探索九寨沟的绝美风光',
    price: 3899,
    image: 'https://images.unsplash.com/photo-1433838552652-f9a46b332c40?w=600&q=80',
    duration: '4天3晚',
    groupSize: '15',
    rating: 4.8,
    tags: ['自然', '湖泊', '秋天'],
    highlights: ['五花海', '长海', '诺日朗瀑布'],
    includes: ['住宿', '餐饮', '门票', '导游'],
    excludes: ['往返大交通', '个人消费'],
    itinerary: [
      { day: '第一天', content: '抵达成都，前往九寨沟' },
      { day: '第二天', content: '九寨沟景区一日游' },
      { day: '第三天', content: '九寨沟深度游' },
      { day: '第四天', content: '返回成都' }
    ]
  },
  {
    id: 4,
    title: '桂林山水5日游',
    description: '漓江泛舟，阳朔西街，体验诗画江南的美丽风光',
    price: 3299,
    image: 'https://images.unsplash.com/photo-1537531383496-f4749b8032cf?w=600&q=80',
    duration: '5天4晚',
    groupSize: '18',
    rating: 4.7,
    tags: ['山水', '漓江', '古镇'],
    highlights: ['漓江', '阳朔西街', '象鼻山'],
    includes: ['住宿', '餐饮', '门票', '导游'],
    excludes: ['往返大交通', '个人消费'],
    itinerary: [
      { day: '第一天', content: '抵达桂林，游览象鼻山' },
      { day: '第二天', content: '漓江竹筏游' },
      { day: '第三天', content: '阳朔西街，遇龙河' },
      { day: '第四天', content: '龙脊梯田' },
      { day: '第五天', content: '自由购物，返程' }
    ]
  }
]

// 静态数据 - 用户信息
export const userInfo = {
  id: 1,
  username: 'demo_user',
  email: 'demo@example.com',
  phone: '13800138000',
  avatar: 'https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=150&h=150&fit=crop&q=80',
  preferences: {
    favoriteDestinations: [1, 3],
    budget: 'medium',
    travelStyle: ['文化', '自然']
  }
}

// 静态数据 - 公司信息
export const companyInfo = {
  name: 'GoBeyond去远方',
  logo: '/images/logo.svg',
  address: '江苏省无锡市科技大厦',
  phone: '15951746089',
  email: 'yw973862@gmail.com',
  qq: '3060491854',
  about: 'GoBeyond-去远方是一家专业的旅游服务机构，致力于为客户提供最优质的旅游体验。我们拥有丰富的旅游资源和专业的服务团队，为您打造难忘的旅行回忆。'
}