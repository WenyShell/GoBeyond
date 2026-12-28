<template>
  <div class="trend-chart-card">
    <div class="chart-header">
      <div class="chart-title-group">
        <h3 v-if="title" class="chart-title">{{ title }}</h3>
        <p v-if="subtitle" class="chart-subtitle">{{ subtitle }}</p>
      </div>
      <div class="chart-legend">
        <span class="legend-item">
          <span class="legend-dot primary"></span>
          <span>{{ primaryLabel }}</span>
        </span>
        <span v-if="hasSecondary" class="legend-item">
          <span class="legend-dot secondary"></span>
          <span>{{ secondaryLabel }}</span>
        </span>
      </div>
    </div>

    <div v-if="highlights.length > 0" class="chart-badges">
      <span
        v-for="(badge, idx) in highlights"
        :key="idx"
        :class="['chart-badge', badge.tone || 'teal']"
      >
        <span class="badge-dot"></span>
        {{ badge.text }}
      </span>
    </div>

    <div
      class="chart-stage"
      ref="stageRef"
      @mouseleave="activeIndex = -1"
    >
      <svg
        :viewBox="`0 0 ${W} ${H}`"
        class="chart-svg"
        role="img"
        :aria-label="title || '趋势曲线图'"
      >
        <defs>
          <linearGradient :id="`area-p-${uid}`" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="#2d6a4f" stop-opacity="0.2" />
            <stop offset="100%" stop-color="#2d6a4f" stop-opacity="0.01" />
          </linearGradient>
          <linearGradient :id="`area-s-${uid}`" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stop-color="#c87d32" stop-opacity="0.14" />
            <stop offset="100%" stop-color="#c87d32" stop-opacity="0.01" />
          </linearGradient>
        </defs>

        <!-- 极简水平参考线 -->
        <g class="grid-lines">
          <line
            v-for="(yPos, i) in gridYPositions"
            :key="i"
            :x1="PAD.left"
            :x2="W - PAD.right"
            :y1="yPos"
            :y2="yPos"
            stroke="#e6e2d8"
            stroke-width="1"
            stroke-dasharray="4 4"
          />
        </g>

        <!-- Y 轴刻度标签（左：主序列，右：辅序列） -->
        <g class="axis-labels">
          <text
            v-for="(tick, i) in primaryTicks"
            :key="`pt-${i}`"
            :x="PAD.left - 10"
            :y="tick.y + 4"
            text-anchor="end"
            fill="#64748b"
            font-size="11"
          >
            {{ tick.label }}
          </text>
          <template v-if="hasSecondary">
            <text
              v-for="(tick, i) in secondaryTicks"
              :key="`st-${i}`"
              :x="W - PAD.right + 10"
              :y="tick.y + 4"
              text-anchor="start"
              fill="#b45309"
              font-size="11"
            >
              {{ tick.label }}
            </text>
          </template>
        </g>

        <!-- 高亮区间（如最佳季节） -->
        <rect
          v-for="(band, idx) in highlightBands"
          :key="`band-${idx}`"
          :x="band.x"
          :y="PAD.top"
          :width="band.width"
          :height="plotH"
          rx="6"
          fill="#2d6a4f"
          fill-opacity="0.07"
        />

        <!-- 辅曲线面积与路径 -->
        <path v-if="hasSecondary && secondaryAreaPath" :d="secondaryAreaPath" :fill="`url(#area-s-${uid})`" />
        <path
          v-if="hasSecondary && secondaryLinePath"
          :d="secondaryLinePath"
          fill="none"
          stroke="#c87d32"
          stroke-width="2.2"
          stroke-linecap="round"
          stroke-linejoin="round"
        />

        <!-- 主曲线面积与路径 -->
        <path v-if="primaryAreaPath" :d="primaryAreaPath" :fill="`url(#area-p-${uid})`" />
        <path
          v-if="primaryLinePath"
          :d="primaryLinePath"
          fill="none"
          stroke="#2d6a4f"
          stroke-width="2.6"
          stroke-linecap="round"
          stroke-linejoin="round"
        />

        <!-- 关键标注节点（如低谷/高点） -->
        <g v-for="(anno, idx) in normalizedAnnotations" :key="`anno-${idx}`">
          <circle
            :cx="anno.x"
            :cy="anno.y"
            r="5.5"
            fill="#ffffff"
            :stroke="anno.tone === 'gold' ? '#b86b35' : '#1b4332'"
            stroke-width="2.5"
          />
          <g :transform="`translate(${anno.labelX}, ${anno.labelY})`">
            <rect
              x="-38"
              y="-12"
              width="76"
              height="22"
              rx="6"
              :fill="anno.tone === 'gold' ? '#fbf3ea' : '#eef5f0'"
              :stroke="anno.tone === 'gold' ? '#e7c9a7' : '#c6ddd0'"
              stroke-width="1"
            />
            <text
              x="0"
              y="3"
              text-anchor="middle"
              font-size="10.5"
              font-weight="600"
              :fill="anno.tone === 'gold' ? '#9a5424' : '#1b4332'"
            >
              {{ anno.label }}
            </text>
          </g>
        </g>

        <!-- 悬停垂直参考线与激活点 -->
        <g v-if="activeIndex >= 0 && primaryPoints[activeIndex]">
          <line
            :x1="primaryPoints[activeIndex].x"
            :x2="primaryPoints[activeIndex].x"
            :y1="PAD.top"
            :y2="PAD.top + plotH"
            stroke="#94a3b8"
            stroke-width="1"
            stroke-dasharray="3 3"
          />
          <circle
            :cx="primaryPoints[activeIndex].x"
            :cy="primaryPoints[activeIndex].y"
            r="5.5"
            fill="#2d6a4f"
            stroke="#ffffff"
            stroke-width="2.5"
          />
          <circle
            v-if="hasSecondary && secondaryPoints[activeIndex]"
            :cx="secondaryPoints[activeIndex].x"
            :cy="secondaryPoints[activeIndex].y"
            r="5"
            fill="#c87d32"
            stroke="#ffffff"
            stroke-width="2.5"
          />
        </g>

        <!-- X 轴标签 -->
        <g class="x-labels">
          <text
            v-for="(pt, idx) in primaryPoints"
            :key="`x-${idx}`"
            :x="pt.x"
            :y="H - 10"
            text-anchor="middle"
            :fill="activeIndex === idx ? '#0f766e' : '#64748b'"
            :font-weight="activeIndex === idx ? '700' : '500'"
            font-size="11.5"
          >
            {{ labels[idx] }}
          </text>
        </g>

        <!-- 透明交互热区（支持悬停、点击、键盘焦点与触摸） -->
        <g class="hit-zones">
          <rect
            v-for="(pt, idx) in primaryPoints"
            :key="`hit-${idx}`"
            :x="pt.hitX"
            :y="PAD.top"
            :width="pt.hitW"
            :height="plotH + 28"
            fill="transparent"
            tabindex="0"
            role="button"
            :aria-label="`${labels[idx]}: ${primaryLabel} ${formatVal(primaryData[idx], primaryUnit)}`"
            @mouseenter="activeIndex = idx"
            @focus="activeIndex = idx"
            @click="activeIndex = idx"
            @touchstart.passive="activeIndex = idx"
          />
        </g>
      </svg>

      <!-- 精确浮层 Tooltip -->
      <div
        v-if="activeIndex >= 0 && primaryPoints[activeIndex]"
        class="chart-tooltip"
        :style="tooltipStyle"
      >
        <div class="tooltip-head">{{ labels[activeIndex] }}</div>
        <div class="tooltip-row">
          <span class="legend-dot primary"></span>
          <span class="tooltip-name">{{ primaryLabel }}</span>
          <strong>{{ formatVal(primaryData[activeIndex], primaryUnit, primaryPrefix) }}</strong>
        </div>
        <div v-if="hasSecondary" class="tooltip-row">
          <span class="legend-dot secondary"></span>
          <span class="tooltip-name">{{ secondaryLabel }}</span>
          <strong>{{ formatVal(secondaryData[activeIndex], secondaryUnit, secondaryPrefix) }}</strong>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * 绘制行程价格与人气等时间序列。Props 提供标题、横轴标签、主副指标及标注，
 * 副指标可省略。无 Emits，悬停和触摸反馈只在图表内部更新。
 */
import { computed, ref } from 'vue'

const props = defineProps({
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  labels: { type: Array, default: () => [] },
  primaryData: { type: Array, default: () => [] },
  primaryLabel: { type: String, default: '指标一' },
  primaryUnit: { type: String, default: '' },
  primaryPrefix: { type: String, default: '' },
  secondaryData: { type: Array, default: () => [] },
  secondaryLabel: { type: String, default: '指标二' },
  secondaryUnit: { type: String, default: '' },
  secondaryPrefix: { type: String, default: '' },
  highlights: { type: Array, default: () => [] },
  highlightIndices: { type: Array, default: () => [] },
  annotations: { type: Array, default: () => [] }
})

const uid = Math.random().toString(36).slice(2, 8)
const activeIndex = ref(-1)
const stageRef = ref(null)

const W = 680
const H = 252
const PAD = { top: 28, right: 54, bottom: 34, left: 56 }
const plotW = W - PAD.left - PAD.right
const plotH = H - PAD.top - PAD.bottom

const hasSecondary = computed(() => Array.isArray(props.secondaryData) && props.secondaryData.length === props.labels.length && props.secondaryData.length > 0)

const computeBounds = (arr) => {
  const nums = arr.map(v => Number(v) || 0)
  if (!nums.length) return { min: 0, max: 100 }
  const rawMin = Math.min(...nums)
  const rawMax = Math.max(...nums)
  if (rawMin === rawMax) {
    const pad = Math.max(Math.abs(rawMax) * 0.2, 5)
    return { min: Math.max(0, rawMin - pad), max: rawMax + pad }
  }
  const span = rawMax - rawMin
  const min = rawMin < 0 ? rawMin - span * 0.14 : Math.max(0, rawMin - span * 0.16)
  const max = rawMax + span * 0.18
  return { min, max }
}

const primaryBounds = computed(() => computeBounds(props.primaryData))
const secondaryBounds = computed(() => computeBounds(props.secondaryData))

// 两条序列共用横轴，各自按指标范围映射纵坐标。
const buildPoints = (data, bounds) => {
  const n = props.labels.length
  if (!n) return []
  const step = n > 1 ? plotW / (n - 1) : 0
  return data.map((val, idx) => {
    const num = Number(val) || 0
    const x = n > 1 ? PAD.left + idx * step : PAD.left + plotW / 2
    const ratio = (num - bounds.min) / (bounds.max - bounds.min || 1)
    const y = PAD.top + plotH - Math.max(0, Math.min(1, ratio)) * plotH
    const hitW = n > 1 ? step : plotW
    const hitX = Math.max(PAD.left, x - hitW / 2)
    return { x, y, val: num, hitX, hitW }
  })
}

const primaryPoints = computed(() => buildPoints(props.primaryData, primaryBounds.value))
const secondaryPoints = computed(() => hasSecondary.value ? buildPoints(props.secondaryData, secondaryBounds.value) : [])

const buildSmoothPath = (pts) => {
  if (!pts.length) return ''
  if (pts.length === 1) return `M ${pts[0].x} ${pts[0].y}`
  let d = `M ${pts[0].x.toFixed(1)} ${pts[0].y.toFixed(1)}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[Math.max(i - 1, 0)]
    const p1 = pts[i]
    const p2 = pts[i + 1]
    const p3 = pts[Math.min(i + 2, pts.length - 1)]
    const cp1x = p1.x + (p2.x - p0.x) / 6
    // 限制控制点高度，避免曲线超出绘图区。
    const cp1y = Math.max(PAD.top, Math.min(PAD.top + plotH, p1.y + (p2.y - p0.y) / 6))
    const cp2x = p2.x - (p3.x - p1.x) / 6
    const cp2y = Math.max(PAD.top, Math.min(PAD.top + plotH, p2.y - (p3.y - p1.y) / 6))
    d += ` C ${cp1x.toFixed(1)} ${cp1y.toFixed(1)}, ${cp2x.toFixed(1)} ${cp2y.toFixed(1)}, ${p2.x.toFixed(1)} ${p2.y.toFixed(1)}`
  }
  return d
}

const buildAreaPath = (pts, linePath) => {
  if (!pts.length || !linePath) return ''
  const bottom = PAD.top + plotH
  const last = pts[pts.length - 1]
  const first = pts[0]
  return `${linePath} L ${last.x.toFixed(1)} ${bottom} L ${first.x.toFixed(1)} ${bottom} Z`
}

const primaryLinePath = computed(() => buildSmoothPath(primaryPoints.value))
const primaryAreaPath = computed(() => buildAreaPath(primaryPoints.value, primaryLinePath.value))
const secondaryLinePath = computed(() => buildSmoothPath(secondaryPoints.value))
const secondaryAreaPath = computed(() => buildAreaPath(secondaryPoints.value, secondaryLinePath.value))

const gridYPositions = computed(() => {
  const count = 4
  return Array.from({ length: count }, (_, i) => PAD.top + (plotH * i) / (count - 1))
})

const formatAxisTick = (val, prefix, unit) => {
  const rounded = Math.abs(val) >= 100 ? Math.round(val) : Math.round(val * 10) / 10
  return `${prefix}${rounded}${unit}`
}

const primaryTicks = computed(() => {
  const { min, max } = primaryBounds.value
  return gridYPositions.value.map((y, i) => {
    const val = max - ((max - min) * i) / (gridYPositions.value.length - 1)
    return { y, label: formatAxisTick(val, props.primaryPrefix, props.primaryUnit) }
  })
})

const secondaryTicks = computed(() => {
  const { min, max } = secondaryBounds.value
  return gridYPositions.value.map((y, i) => {
    const val = max - ((max - min) * i) / (gridYPositions.value.length - 1)
    return { y, label: formatAxisTick(val, props.secondaryPrefix, props.secondaryUnit) }
  })
})

const highlightBands = computed(() => {
  const pts = primaryPoints.value
  if (!pts.length || !props.highlightIndices.length) return []
  const step = pts.length > 1 ? plotW / (pts.length - 1) : plotW
  return props.highlightIndices
    .filter(idx => idx >= 0 && idx < pts.length)
    .map(idx => ({
      x: Math.max(PAD.left, pts[idx].x - step * 0.42),
      width: Math.min(step * 0.84, W - PAD.right - Math.max(PAD.left, pts[idx].x - step * 0.42))
    }))
})

const normalizedAnnotations = computed(() => {
  return props.annotations
    .map(a => {
      const series = a.series === 'secondary' && hasSecondary.value ? secondaryPoints.value : primaryPoints.value
      const pt = series[a.index]
      if (!pt) return null
      const labelX = Math.max(PAD.left + 40, Math.min(W - PAD.right - 40, pt.x))
      const labelY = pt.y > PAD.top + 32 ? pt.y - 18 : pt.y + 24
      return { ...a, x: pt.x, y: pt.y, labelX, labelY }
    })
    .filter(Boolean)
})

const tooltipStyle = computed(() => {
  const pt = primaryPoints.value[activeIndex.value]
  if (!pt) return {}
  const pctX = (pt.x / W) * 100
  const alignRight = pctX > 66
  return {
    left: `${pctX}%`,
    top: '12px',
    transform: alignRight ? 'translateX(-105%)' : 'translateX(10px)'
  }
})

const formatVal = (val, unit = '', prefix = '') => {
  const n = Number(val)
  const text = Number.isFinite(n) ? (Number.isInteger(n) ? String(n) : n.toFixed(1)) : '0'
  return `${prefix}${text}${unit}`
}
</script>

<style scoped>
.trend-chart-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 22px 24px 18px;
}

.chart-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.chart-title {
  font-family: var(--font-serif);
  font-size: 1.15rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 3px;
}

.chart-subtitle {
  font-size: 0.84rem;
  color: #6f6c64;
}

.chart-legend {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 0.82rem;
  font-weight: 500;
  color: #4a4842;
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.legend-dot.primary { background: #2d6a4f; }
.legend-dot.secondary { background: #c87d32; }

.chart-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}

.chart-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 0.78rem;
  font-weight: 500;
  padding: 3px 10px;
  border-radius: 6px;
}

.chart-badge.teal {
  background: #eef5f0;
  color: #1b4332;
  border: 1px solid #d5e5db;
}

.chart-badge.gold {
  background: #fbf3ea;
  color: #9a5424;
  border: 1px solid #edd8be;
}

.badge-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.chart-stage {
  position: relative;
  width: 100%;
}

.chart-svg {
  width: 100%;
  height: auto;
  display: block;
  overflow: visible;
}

.hit-zones rect {
  cursor: pointer;
  outline: none;
}

.chart-tooltip {
  position: absolute;
  pointer-events: none;
  background: rgba(15, 23, 42, 0.92);
  backdrop-filter: blur(8px);
  color: #ffffff;
  border-radius: 12px;
  padding: 10px 14px;
  min-width: 146px;
  box-shadow: 0 12px 28px rgba(15, 23, 42, 0.24);
  z-index: 10;
  transition: left 0.12s ease;
}

.tooltip-head {
  font-size: 0.78rem;
  color: #99f6e4;
  font-weight: 700;
  margin-bottom: 6px;
}

.tooltip-row {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 0.82rem;
  line-height: 1.55;
}

.tooltip-name {
  color: #cbd5e1;
  margin-right: auto;
}

.tooltip-row strong {
  color: #ffffff;
  font-weight: 700;
}

@media (max-width: 600px) {
  .trend-chart-card {
    padding: 16px 14px 14px;
  }
}
</style>
