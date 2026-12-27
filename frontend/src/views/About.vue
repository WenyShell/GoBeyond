<template>
  <div class="about-page">
    <!-- 杂志页头 -->
    <section class="editorial-header">
      <div class="container">
        <h1 class="editorial-title">关于去远方</h1>
        <p class="editorial-lead">
          从 2015 年开始做国内小团与行程定制，我们更在意行程节奏是否舒服、住得是否踏实，以及账单是否清楚。
        </p>
      </div>
    </section>

    <!-- 克制细线数据栏 -->
    <section class="stats-band">
      <div class="container">
        <div class="stats-row">
          <div v-for="stat in stats" :key="stat.label" class="stat-item">
            <strong class="stat-num">{{ stat.value }}</strong>
            <span class="stat-label">{{ stat.label }}</span>
          </div>
        </div>
      </div>
    </section>

    <!-- 杂志长文叙事 + 实景配图 -->
    <section class="about-section">
      <div class="container">
        <div class="story-layout">
          <div class="story-body">
            <h2>为什么做小团，而不是大巴跟团</h2>
            <p>
              GoBeyond 去远方成立于 2015 年。最早我们只有几位常年跑川西和云南的领队，帮身边的朋友规划路线、订车和找靠谱的本地民宿。
            </p>
            <p>
              很多人的假期只有五六天，如果把时间耗在清晨五点集合、排队进购物店和赶场式打卡上，旅行反而比上班更累。所以从第一条线路起，我们就把团期控制在 2-12 人，路线全部自己实地走过，再根据淡旺季路况和客人的反馈每年微调。
            </p>
            <p>
              现在我们的线路覆盖川西、云南、新疆、西藏、海南和江南等地，既可以直接按固定团期下单，也接受家庭、朋友或小团队按自己的日期单独定制。
            </p>
          </div>

          <figure class="story-figure">
            <img
              src="/images/gobeyond/banner-dali.jpg"
              alt="大理洱海实景"
              @error="handleImageError"
            />
            <figcaption>大理海西清晨，多数行程会在这里留出半天自由骑行时间。</figcaption>
          </figure>
        </div>
      </div>
    </section>

    <!-- 四条做事原则（克制 2x2 细线排版，不用圆底图标卡） -->
    <section class="about-section alt-surface">
      <div class="container">
        <h2 class="section-heading">我们坚持的四件事</h2>
        <div class="principles-grid">
          <article v-for="(item, idx) in principles" :key="item.title" class="principle-cell">
            <span class="principle-num">0{{ idx + 1 }}</span>
            <h3>{{ item.title }}</h3>
            <p>{{ item.desc }}</p>
          </article>
        </div>
      </div>
    </section>

    <!-- 底部行动引导 -->
    <section class="about-section">
      <div class="container">
        <div class="about-footer-cta">
          <div>
            <h2>可以先看看当季线路，或者直接聊聊你的计划</h2>
            <p>不确定选哪条线、几月去更合适，都可以发一份咨询单给顾问。</p>
          </div>
          <div class="cta-actions">
            <Button type="primary" size="large" @click="router.push('/tours')">查看在售线路</Button>
            <Button size="large" @click="router.push('/contact#inquiry')">填写咨询单</Button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import { Button } from '@/components/ui'
import { handleImageError } from '@/utils/media'

const router = useRouter()

const stats = [
  { value: '10万+', label: '累计服务旅客' },
  { value: '200+', label: '合作目的地与营地' },
  { value: '98.6%', label: '出行后好评率' },
  { value: '15年', label: '核心研发与领队经验' }
]

const principles = [
  {
    title: '报价写明包含与不含',
    desc: '住宿标准、用车车型、门票和餐食在详情页逐条列出，途中不推强制自费，也不安排购物店。'
  },
  {
    title: '按人找路线，不硬凑行程',
    desc: '带老人小孩出行会减少长距离拉车与高海拔过夜；喜欢拍照的团期会尽量避开正午高峰入园。'
  },
  {
    title: '合作酒店与民宿每年复核',
    desc: '优先挑选交通便利、卫生和隔音靠谱的酒店与在地民宿，高海拔地区尽量安排低海拔镇区住宿。'
  },
  {
    title: '行前与行中同一位顾问跟进',
    desc: '从咨询、下单到出发当天的接机提醒和突发天气调整，均由熟悉该线路的顾问直接对接。'
  }
]
</script>

<style scoped>
.about-page {
  min-height: 100vh;
}

.editorial-header {
  padding: 52px 0 36px;
  border-bottom: 1px solid #e6e2d8;
  background: #faf9f6;
}

.editorial-title {
  font-family: var(--font-serif);
  font-size: 2.35rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 10px;
}

.editorial-lead {
  font-size: 1rem;
  color: #4a4842;
  max-width: 640px;
  line-height: 1.75;
}

.stats-band {
  background: #ffffff;
  border-bottom: 1px solid #e6e2d8;
}

.stats-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
}

.stat-item {
  padding: 26px 20px;
  border-right: 1px solid #efece4;
}

.stat-item:last-child {
  border-right: none;
}

.stat-num {
  display: block;
  font-family: var(--font-serif);
  font-size: 1.85rem;
  font-weight: 700;
  color: #1b4332;
  margin-bottom: 4px;
}

.stat-label {
  font-size: 0.86rem;
  color: #6f6c64;
}

.about-section {
  padding: 64px 0;
}

.about-section.alt-surface {
  background: #f3f1eb;
  border-top: 1px solid #e6e2d8;
  border-bottom: 1px solid #e6e2d8;
}

.story-layout {
  display: grid;
  grid-template-columns: 1.15fr 1fr;
  gap: 48px;
  align-items: start;
}

.story-body h2,
.section-heading {
  font-family: var(--font-serif);
  font-size: 1.65rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 20px;
}

.story-body p {
  font-size: 0.96rem;
  color: #4a4842;
  line-height: 1.9;
  margin-bottom: 16px;
}

.story-figure {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  overflow: hidden;
}

.story-figure img {
  width: 100%;
  aspect-ratio: 4 / 3;
  object-fit: cover;
}

.story-figure figcaption {
  padding: 12px 16px;
  font-size: 0.84rem;
  color: #6f6c64;
  border-top: 1px solid #efece4;
}

.principles-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
}

.principle-cell {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 8px;
  padding: 24px 26px;
}

.principle-num {
  display: inline-block;
  font-family: var(--font-serif);
  font-size: 0.86rem;
  color: #b86b35;
  font-weight: 600;
  margin-bottom: 8px;
}

.principle-cell h3 {
  font-family: var(--font-serif);
  font-size: 1.1rem;
  color: #1c1b18;
  margin-bottom: 8px;
}

.principle-cell p {
  font-size: 0.9rem;
  color: #4a4842;
  line-height: 1.75;
}

.about-footer-cta {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 34px 38px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
}

.about-footer-cta h2 {
  font-family: var(--font-serif);
  font-size: 1.45rem;
  color: #1c1b18;
  margin-bottom: 6px;
}

.about-footer-cta p {
  font-size: 0.92rem;
  color: #6f6c64;
}

.cta-actions {
  display: flex;
  gap: 12px;
  flex-shrink: 0;
}

@media (max-width: 960px) {
  .stats-row { grid-template-columns: repeat(2, 1fr); }
  .stat-item { border-bottom: 1px solid #efece4; }
  .story-layout,
  .principles-grid { grid-template-columns: 1fr; }
  .about-footer-cta { flex-direction: column; align-items: flex-start; padding: 26px; }
}

@media (max-width: 560px) {
  .stats-row { grid-template-columns: 1fr; }
  .stat-item { border-right: none; }
}
</style>
