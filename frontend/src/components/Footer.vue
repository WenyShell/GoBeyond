<template>
  <footer class="main-footer">
    <div class="footer-container">
      <div class="footer-grid">
        <div class="footer-brand">
          <div class="brand-row">
            <BrandLogo theme="dark" size="md" />
          </div>
          <p class="brand-desc">
            专注国内小团与行程定制。川西、云南、新疆、江南等地线路均由团队实地踩线整理，行程与报价透明公开。
          </p>
        </div>

        <div class="footer-col">
          <h4>页面导航</h4>
          <ul>
            <li v-for="link in quickLinks" :key="link.path">
              <router-link :to="link.path">{{ link.name }}</router-link>
            </li>
          </ul>
        </div>

        <div class="footer-col">
          <h4>服务入口</h4>
          <ul>
            <li><router-link to="/contact#inquiry">在线行程咨询</router-link></li>
            <li><router-link to="/profile?tab=orders">我的订单</router-link></li>
            <li><router-link to="/profile?tab=inquiries">我的咨询记录</router-link></li>
            <li><router-link to="/profile?tab=favorites">我的收藏</router-link></li>
          </ul>
        </div>

        <div class="footer-col">
          <h4>联系信息</h4>
          <div class="contact-list">
            <p><Icon name="phone" :size="15" color="#c87d32" /> 15951746089（09:00-21:00）</p>
            <p><Icon name="mail" :size="15" color="#c87d32" /> yw973862@gmail.com</p>
            <p><Icon name="map-location" :size="15" color="#c87d32" /> 江苏省无锡市科技大厦</p>
          </div>
        </div>
      </div>

      <div class="footer-bottom">
        <p>&copy; 2026 GoBeyond 去远方</p>
        <p>每日 09:00-21:00 人工顾问在线</p>
      </div>
    </div>
  </footer>
</template>

<script setup>
import { Icon } from './ui'
import BrandLogo from './BrandLogo.vue'

const quickLinks = [
  { name: '首页', path: '/' },
  { name: '目的地', path: '/destinations' },
  { name: '精选线路', path: '/tours' },
  { name: '关于我们', path: '/about' },
  { name: '联系我们', path: '/contact' }
]
</script>

<style scoped>
.main-footer {
  background: #18231d;
  color: #d8d5cc;
  padding: 56px 0 28px;
  margin-top: 64px;
  border-top: 1px solid #27362e;
}

.footer-container {
  max-width: 1220px;
  margin: 0 auto;
  padding: 0 24px;
}

.footer-grid {
  display: grid;
  grid-template-columns: 1.5fr 1fr 1fr 1.3fr;
  gap: 40px;
  padding-bottom: 36px;
  border-bottom: 1px solid rgba(250, 249, 246, 0.12);
}

.brand-row {
  margin-bottom: 14px;
}

.brand-desc {
  color: #a9b2ab;
  font-size: 0.9rem;
  line-height: 1.75;
  max-width: 340px;
}

.footer-col h4 {
  font-family: var(--font-serif);
  font-size: 0.98rem;
  font-weight: 600;
  color: #faf9f6;
  margin-bottom: 14px;
}

.footer-col ul {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.footer-col a {
  color: #b4bcb6;
  font-size: 0.88rem;
  transition: color 0.2s;
}

.footer-col a:hover {
  color: #faf9f6;
}

.contact-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.contact-list p {
  display: flex;
  align-items: center;
  gap: 9px;
  font-size: 0.88rem;
  color: #b4bcb6;
}

.footer-bottom {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 22px;
  font-size: 0.82rem;
  color: #848e87;
  flex-wrap: wrap;
  gap: 12px;
}

@media (max-width: 960px) {
  .footer-grid {
    grid-template-columns: repeat(2, 1fr);
    gap: 28px;
  }
}

@media (max-width: 600px) {
  .footer-grid {
    grid-template-columns: 1fr;
  }
  .footer-bottom {
    flex-direction: column;
    text-align: center;
  }
}
</style>
