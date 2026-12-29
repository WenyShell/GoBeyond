import assert from 'node:assert/strict'
import { access, readFile } from 'node:fs/promises'
import test from 'node:test'
import { dedupeRecommendationReasons } from '../src/utils/recommendations.js'

const read = rel => readFile(new URL(rel, import.meta.url), 'utf8')

async function jpegSize(rel) {
  const buf = await readFile(new URL(rel, import.meta.url))
  let offset = 2
  while (offset + 9 < buf.length) {
    if (buf[offset] !== 0xff) {
      offset += 1
      continue
    }
    const marker = buf[offset + 1]
    if (marker >= 0xc0 && marker <= 0xcf && ![0xc4, 0xc8, 0xcc].includes(marker)) {
      return { height: buf.readUInt16BE(offset + 5), width: buf.readUInt16BE(offset + 7) }
    }
    offset += 2 + buf.readUInt16BE(offset + 2)
  }
  throw new Error(`无法解析 JPEG 尺寸: ${rel}`)
}

test('P1-01 移动端个人中心布局与订单头部允许收缩，不再横向溢出', async () => {
  const profile = await read('../src/views/Profile.vue')
  assert.match(profile, /\.profile-layout \{ grid-template-columns: minmax\(0, 1fr\); \}/)
  assert.match(profile, /\.profile-sidebar,\s*\n\.profile-main \{\s*\n\s*min-width: 0;/)
  assert.match(profile, /\.order-header \{[\s\S]*?flex-wrap: wrap;/)
  assert.match(profile, /\.order-no-wrap \{[^}]*min-width: 0;/s)
  assert.match(profile, /\.order-head-right \{[\s\S]*?flex-shrink: 0;/)
  assert.match(profile, /\.panel-card \{\s*\n\s*min-width: 0;/)
  assert.match(profile, /\.inquiry-content-text \{[^}]*overflow-wrap: anywhere;/s)
})

test('P1-01/P2 移动端个人中心四张统计卡保持 2×2，不再各占一行', async () => {
  const profile = await read('../src/views/Profile.vue')
  const mobile = profile.slice(profile.indexOf('@media (max-width: 680px)'))
  assert.match(mobile, /\.stats-overview \{\s*\n\s*grid-template-columns: repeat\(2, minmax\(0, 1fr\)\);/)
  assert.doesNotMatch(mobile, /\.stats-overview,\s*\n\s*\.fav-grid/)
  assert.match(profile, /\.stats-overview \{\s*\n\s*display: grid;\s*\n\s*grid-template-columns: repeat\(4, minmax\(0, 1fr\)\);/)
})

test('P1-02 目的地与横幅配图为语义匹配的横图，且保持原文件名', async () => {
  const destNames = [
    'dest-sanya.jpg', 'dest-lijiang.jpg', 'dest-zhangjiajie.jpg', 'dest-jiuzhaigou.jpg',
    'dest-guilin.jpg', 'dest-jiangnan.jpg', 'dest-dali.jpg', 'dest-kanas.jpg'
  ]
  const bannerNames = [
    'banner-kanas.jpg', 'banner-dali.jpg', 'banner-guilin.jpg', 'banner-jiangnan.jpg', 'banner-sanya.jpg'
  ]
  for (const name of destNames) {
    const { width, height } = await jpegSize(`../../src/main/resources/static/images/gobeyond/${name}`)
    assert.ok(width >= 1200 && height >= 800, `${name} 尺寸过小: ${width}x${height}`)
    assert.ok(width > height, `${name} 应为横图: ${width}x${height}`)
  }
  for (const name of bannerNames) {
    const { width, height } = await jpegSize(`../../src/main/resources/static/images/gobeyond/${name}`)
    assert.ok(width >= 1600 && height >= 1000, `${name} 尺寸过小: ${width}x${height}`)
    assert.ok(width > height, `${name} 应为横图: ${width}x${height}`)
  }
  const credits = await read('../../src/main/resources/static/images/gobeyond/CREDITS.md')
  for (const name of [...destNames, ...bannerNames, 'tour-family-beach.jpg']) {
    assert.match(credits, new RegExp(name.replace('.', '\\.')))
  }
  const tourBeach = await jpegSize('../../src/main/resources/static/images/gobeyond/tour-family-beach.jpg')
  assert.ok(tourBeach.width >= 1200 && tourBeach.height >= 800 && tourBeach.width > tourBeach.height, `tour-family-beach.jpg 尺寸异常: ${tourBeach.width}x${tourBeach.height}`)
  assert.doesNotMatch(credits, /existing project asset|project asset/i)
  assert.match(credits, /CC BY|CC0|CC BY-SA/)
})

test('复审返修: 首页查看全部按钮触控高度 >= 44px 且冷启动不提前挂载废弃默认轮播图', async () => {
  const home = await read('../src/views/Home.vue')
  assert.match(home, /\.section-more \{[\s\S]*?display: inline-flex;[\s\S]*?min-height: 44px;/)
  assert.match(home, /const carouselItems = ref\(\[\]\)/)
  const vueConfig = await read('../vue.config.js')
  assert.match(vueConfig, /keepAlive:\s*true/)
  assert.match(vueConfig, /127\.0\.0\.1:8082/)
})

test('复审返修: 确认框按 Esc 或点击关闭后恢复焦点到原触发元素', async () => {
  const message = await read('../src/utils/message.js')
  assert.match(message, /function captureReturnFocusTarget/)
  assert.match(message, /function restoreReturnFocus/)
  assert.match(message, /const returnFocusTarget = captureReturnFocusTarget\(options\)/)
  assert.match(message, /restoreReturnFocus\(returnFocusTarget\)/)
})

test('复审返修: 移动端 390px 个人中心压缩侧栏并将订单面板提至趋势图之前', async () => {
  const profile = await read('../src/views/Profile.vue')
  const mobile = profile.slice(profile.indexOf('@media (max-width: 680px)'))
  assert.match(mobile, /\.profile-page > \.container \{[\s\S]*?display: flex;[\s\S]*?flex-direction: column;/)
  assert.match(mobile, /\.profile-layout \{[\s\S]*?order: 2;/)
  assert.match(mobile, /\.trend-overview \{[\s\S]*?order: 3;/)
  assert.match(mobile, /\.sidebar-nav \{[\s\S]*?grid-template-columns: repeat\(2, minmax\(0, 1fr\)\);/)
})

test('P1-02 详情 Hero 调整取景并保留移动端主体', async () => {
  const detail = await read('../src/views/DestinationDetail.vue')
  assert.match(detail, /\.hero-bg \{[\s\S]*?object-position: center 42%;/)
  assert.match(detail, /@media \(max-width: 640px\) \{[\s\S]*?\.hero-section \{\s*\n\s*height: 360px;/)
})

test('P2 首页 Hero 标题按语义短语保持不拆词', async () => {
  const home = await read('../src/views/Home.vue')
  assert.match(home, /heroTitleParts/)
  assert.match(home, /class="hero-title-part"/)
  assert.match(home, /\.hero-title-part \{\s*\n\s*display: inline-block;\s*\n\s*white-space: nowrap;/)
  assert.match(home, /word-break: keep-all;/)
})

test('P2 banner3.svg 与兜底图在前后端静态目录均存在且自包含', async () => {
  for (const rel of [
    '../public/images/banner/banner3.svg',
    '../public/images/fallback-travel.svg',
    '../../src/main/resources/static/images/banner/banner3.svg',
    '../../src/main/resources/static/images/fallback-travel.svg'
  ]) {
    await access(new URL(rel, import.meta.url))
  }
  const banner3 = await read('../public/images/banner/banner3.svg')
  const backendBanner3 = await read('../../src/main/resources/static/images/banner/banner3.svg')
  assert.equal(banner3, backendBanner3)
  assert.doesNotMatch(banner3, /(?:xlink:href|href|src)=["']https?:/)
  assert.match(banner3, /<svg[\s\S]*viewBox=/)
  const fallback = await read('../public/images/fallback-travel.svg')
  assert.match(fallback, /viewBox="0 0 1200 750"/)
})

test('P2 确认框移动端按钮顺序为主操作在右、主操作非品牌绿且触控高度 >= 44px', async () => {
  const message = await read('../src/utils/message.js')
  const renderBlock = message.slice(message.indexOf('render() {'), message.indexOf('function mountMessageBox'))
  const cancelIndex = renderBlock.indexOf('messagebox-btn-cancel')
  const confirmIndex = renderBlock.indexOf('messagebox-btn-confirm')
  assert.ok(cancelIndex > 0 && confirmIndex > cancelIndex, '取消按钮需在 DOM 中先于主按钮')
  assert.match(message, /\.messagebox-btn \{\s*\n\s*min-height: 44px;/)
  assert.match(message, /\.messagebox-close \{\s*\n\s*width: 44px;\s*\n\s*height: 44px;/)
  assert.match(message, /\.messagebox-footer \{ flex-direction: row; \}/)
  const confirmBlock = message.slice(message.indexOf('.messagebox-btn-confirm {'))
  const confirmRule = confirmBlock.slice(0, confirmBlock.indexOf('}'))
  assert.doesNotMatch(confirmRule, /#1b4332|#2d6a4f/)
  assert.match(confirmRule, /background: #9a5a2c;/)
})

test('P2 移动端菜单、胶囊与触控目标统一 >= 44px', async () => {
  const header = await read('../src/components/Header.vue')
  assert.match(header, /\.mobile-toggle \{[\s\S]*?width: 44px;\s*\n\s*height: 44px;/)
  assert.match(header, /\.mobile-nav-item \{[\s\S]*?min-height: 44px;/)
  assert.match(header, /\.mobile-search button \{[\s\S]*?min-height: 44px;/)
  assert.match(header, /\.auth-login-btn \{[\s\S]*?min-height: 44px;/)
  const css = await read('../src/assets/styles/index.css')
  assert.match(css, /\.travel-chip \{[\s\S]*?min-height: 44px;/)
  const profile = await read('../src/views/Profile.vue')
  assert.match(profile, /\.pill-btn \{[\s\S]*?min-height: 44px;/)
  assert.match(profile, /\.nav-btn \{[\s\S]*?min-height: 44px;/)
  const tours = await read('../src/views/Tours.vue')
  assert.match(tours, /\.chip-btn \{[\s\S]*?min-height: 44px;/)
})

test('P2 顶栏搜索在 1024 宽度使用不截断的紧凑占位与宽度', async () => {
  const header = await read('../src/components/Header.vue')
  assert.match(header, /compactSearch/)
  assert.match(header, /'搜索目的地或线路\.\.\.'/)
  assert.match(header, /@media \(max-width: 1120px\) \{[\s\S]*?\.global-search \{\s*\n\s*width: 208px;/)
  assert.match(header, /@media \(max-width: 1000px\)/)
})

test('P2 编辑精选卡副标题去重', async () => {
  const home = await read('../src/views/Home.vue')
  assert.match(home, /dedupeRecommendationReasons/)
  assert.match(home, /v-for="item in recommendationCards"/)
  const items = [
    { id: 1, recommendReason: '高分口碑线，回头客很多', reasons: ['高分口碑线，回头客很多', '本月正值当地最佳出游季'] },
    { id: 2, recommendReason: '近期人气很高的一条口碑线', reasons: ['近期人气很高的一条口碑线'] },
    { id: 3, recommendReason: '高分口碑线，回头客很多', reasons: ['高分口碑线，回头客很多', '编辑部精选的省心纯玩路线'] }
  ]
  const deduped = dedupeRecommendationReasons(items, '结合当季风光与高分口碑为你精选')
  assert.deepEqual(deduped.map(item => item.recommendReason), [
    '高分口碑线，回头客很多',
    '近期人气很高的一条口碑线',
    '编辑部精选的省心纯玩路线'
  ])
  const hidden = dedupeRecommendationReasons([
    { id: 1, recommendReason: '同一句' },
    { id: 2, recommendReason: '同一句' }
  ])
  assert.deepEqual(hidden.map(item => item.recommendReason), ['同一句', ''])
  const sameAsSection = dedupeRecommendationReasons([
    { id: 1, recommendReason: '区块副标题', reasons: ['区块副标题', '备选理由'] }
  ], '区块副标题')
  assert.equal(sameAsSection[0].recommendReason, '备选理由')
})
