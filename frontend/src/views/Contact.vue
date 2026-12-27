<template>
  <div class="contact-page">
    <!-- 杂志页头 -->
    <section class="editorial-header">
      <div class="container">
        <h1 class="editorial-title">联系我们</h1>
        <p class="editorial-lead">
          线路问题、定制报价或订单改期，都可以直接电话联系，或在右侧留下出行需求。
        </p>
      </div>
    </section>

    <!-- 清爽实用左右双栏 -->
    <section class="contact-body">
      <div class="container">
        <div class="contact-split">
          <!-- 左栏：真实联系方式 + 办公时间 + 常见问题 -->
          <div class="info-column">
            <div class="directory-card">
              <h2>直接联系</h2>
              <dl class="contact-dl">
                <div class="dl-row">
                  <dt>客服电话</dt>
                  <dd class="strong-val">15951746089</dd>
                </div>
                <div class="dl-row">
                  <dt>服务时间</dt>
                  <dd>周一至周日 09:00 - 21:00</dd>
                </div>
                <div class="dl-row">
                  <dt>电子邮箱</dt>
                  <dd>yw973862@gmail.com</dd>
                </div>
                <div class="dl-row">
                  <dt>QQ 顾问</dt>
                  <dd>3060491854</dd>
                </div>
                <div class="dl-row">
                  <dt>办公地址</dt>
                  <dd>江苏省无锡市科技大厦</dd>
                </div>
              </dl>
              <p class="response-note">
                工作时段提交的在线咨询，顾问一般会在 30 分钟内电话或站内回复；您也可以在个人中心「我的咨询」查看处理进度。
              </p>
            </div>

            <div class="faq-card">
              <h2>常见问题</h2>
              <details class="faq-item" open>
                <summary class="faq-summary">
                  <span>如何预订在售线路？</span>
                  <Icon name="chevron-down" :size="15" class="faq-chevron" />
                </summary>
                <div class="faq-content">
                  在线路详情页右侧选择出发日期、成人和儿童人数并填写联系人即可下单，提交后可在弹窗或个人中心「我的订单」完成支付。
                </div>
              </details>

              <details class="faq-item">
                <summary class="faq-summary">
                  <span>可以按自己的日期单独定制吗？</span>
                  <Icon name="chevron-down" :size="15" class="faq-chevron" />
                </summary>
                <div class="faq-content">
                  可以。在右侧表单选择「行程定制」，写明目的地、出行日期、人数和大致预算，顾问会按您的要求整理路线和报价。
                </div>
              </details>

              <details class="faq-item">
                <summary class="faq-summary">
                  <span>儿童价怎么计算？</span>
                  <Icon name="chevron-down" :size="15" class="faq-chevron" />
                </summary>
                <div class="faq-content">
                  儿童默认按成人基准价的 50% 计算，不含单独床位；如需占床或调整房型，可在下单备注或咨询单中说明。
                </div>
              </details>

              <details class="faq-item">
                <summary class="faq-summary">
                  <span>临时有事如何取消订单？</span>
                  <Icon name="chevron-down" :size="15" class="faq-chevron" />
                </summary>
                <div class="faq-content">
                  登录个人中心「我的订单」可直接取消待支付或已支付订单，也可以致电客服协助改期。
                </div>
              </details>
            </div>
          </div>

          <!-- 右栏：在线咨询表单（完整复用 InquiryForm.vue） -->
          <div class="form-column">
            <div class="inquiry-card">
              <div class="inquiry-card-head">
                <h2>在线咨询 / 行程定制</h2>
                <p>提交后会生成咨询编号，顾问回复将同步显示在您的个人中心。</p>
              </div>
              <InquiryForm />
            </div>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { Icon } from '@/components/ui'
import InquiryForm from '@/components/InquiryForm.vue'
</script>

<style scoped>
.contact-page {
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
  max-width: 620px;
  line-height: 1.75;
}

.contact-body {
  padding: 40px 0 72px;
}

.contact-split {
  display: grid;
  grid-template-columns: minmax(0, 0.92fr) minmax(0, 1.28fr);
  gap: 28px;
  align-items: start;
}

.directory-card,
.faq-card,
.inquiry-card {
  background: #ffffff;
  border: 1px solid #e6e2d8;
  border-radius: 10px;
  padding: 28px;
}

.directory-card {
  margin-bottom: 22px;
}

.directory-card h2,
.faq-card h2,
.inquiry-card-head h2 {
  font-family: var(--font-serif);
  font-size: 1.32rem;
  font-weight: 600;
  color: #1c1b18;
  margin-bottom: 16px;
}

.contact-dl {
  display: flex;
  flex-direction: column;
}

.dl-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16px;
  padding: 12px 0;
  border-bottom: 1px solid #efece4;
  font-size: 0.92rem;
}

.dl-row:last-child {
  border-bottom: none;
}

.dl-row dt {
  color: #6f6c64;
  flex-shrink: 0;
}

.dl-row dd {
  color: #1c1b18;
  text-align: right;
  font-weight: 500;
}

.dl-row dd.strong-val {
  color: #1b4332;
  font-weight: 700;
  font-size: 1.05rem;
}

.response-note {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid #efece4;
  font-size: 0.85rem;
  color: #6f6c64;
  line-height: 1.7;
}

.faq-item {
  border-bottom: 1px solid #efece4;
}

.faq-item:last-child {
  border-bottom: none;
}

.faq-summary {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 13px 2px;
  font-size: 0.92rem;
  font-weight: 600;
  color: #1c1b18;
  cursor: pointer;
  list-style: none;
}

.faq-summary::-webkit-details-marker {
  display: none;
}

.faq-chevron {
  color: #9a968c;
  transition: transform 0.2s;
}

.faq-item[open] .faq-chevron {
  transform: rotate(180deg);
  color: #1b4332;
}

.faq-content {
  padding: 0 2px 14px;
  font-size: 0.87rem;
  color: #6f6c64;
  line-height: 1.7;
}

.inquiry-card-head {
  padding-bottom: 18px;
  margin-bottom: 20px;
  border-bottom: 1px solid #efece4;
}

.inquiry-card-head h2 {
  margin-bottom: 6px;
}

.inquiry-card-head p {
  font-size: 0.88rem;
  color: #6f6c64;
}

@media (max-width: 960px) {
  .contact-split {
    grid-template-columns: 1fr;
  }
}
</style>
