<template>
  <header class="main-header" :class="{ 'is-scrolled': isScrolled }">
    <div class="header-container">
      <!-- 品牌标识 -->
      <router-link to="/" class="brand-link" aria-label="GoBeyond 去远方首页">
        <BrandLogo theme="light" size="md" />
      </router-link>

      <!-- 导航菜单 -->
      <nav class="nav-menu" aria-label="主导航">
        <ul class="nav-list">
          <li
            v-for="item in navItems"
            :key="item.path"
            :class="['nav-item', { 'is-active': isNavActive(item.path) }]"
            @click="handleSelect(item.path)"
          >
            {{ item.label }}
          </li>
        </ul>
      </nav>

      <!-- 右侧操作区 -->
      <div class="header-actions">
        <!-- 全局搜索框 -->
        <form class="global-search" @submit.prevent="handleSearch">
          <Icon name="search" :size="16" class="search-icon" />
          <input
            v-model="searchQuery"
            type="search"
            class="search-input"
            :placeholder="searchPlaceholder"
            aria-label="搜索旅游线路"
          />
          <button type="submit" class="search-submit">搜索</button>
        </form>

        <!-- 登录态：用户下拉菜单 -->
        <div v-if="isLoggedIn" class="user-menu" v-click-outside="closeDropdown">
          <button type="button" class="user-trigger" @click="toggleDropdown" :aria-expanded="dropdownVisible">
            <span class="user-avatar">
              <img v-if="userAvatar && !avatarBroken" :src="userAvatar" alt="" @error="avatarBroken = true" />
              <template v-else>{{ avatarInitial }}</template>
            </span>
            <span class="username">{{ username }}</span>
            <Icon name="chevron-down" :size="14" :class="['chevron', { 'is-open': dropdownVisible }]" />
          </button>
          <transition name="dropdown">
            <ul v-show="dropdownVisible" class="dropdown-menu">
              <li class="dropdown-item" @click="handleUserCommand('profile')">
                <Icon name="user" :size="15" />
                <span>个人中心</span>
              </li>
              <li class="dropdown-item" @click="handleUserCommand('orders')">
                <Icon name="document" :size="15" />
                <span>我的订单</span>
              </li>
              <li class="dropdown-item" @click="handleUserCommand('inquiries')">
                <Icon name="message" :size="15" />
                <span>我的咨询</span>
              </li>
              <li class="dropdown-item" @click="handleUserCommand('favorites')">
                <Icon name="heart" :size="15" />
                <span>我的收藏</span>
              </li>
              <li class="dropdown-item is-divided is-danger" @click="handleUserCommand('logout')">
                <Icon name="logout" :size="15" />
                <span>退出登录</span>
              </li>
            </ul>
          </transition>
        </div>

        <!-- 未登录态：登录/注册入口 -->
        <div v-else class="auth-buttons">
          <button type="button" class="auth-login-btn" @click="router.push('/login')">登录</button>
          <button type="button" class="auth-register-btn" @click="router.push('/register')">注册</button>
        </div>

        <!-- 移动端菜单开关 -->
        <button
          type="button"
          class="mobile-toggle"
          aria-label="展开菜单"
          @click="mobileMenuOpen = !mobileMenuOpen"
        >
          <Icon :name="mobileMenuOpen ? 'close' : 'menu'" :size="22" />
        </button>
      </div>
    </div>

    <!-- 移动端折叠菜单 -->
    <transition name="dropdown">
      <div v-if="mobileMenuOpen" class="mobile-drawer">
        <form class="mobile-search" @submit.prevent="handleSearch">
          <input
            v-model="searchQuery"
            type="search"
            placeholder="搜索目的地、主题或线路..."
          />
          <button type="submit">搜索</button>
        </form>
        <ul class="mobile-nav-list">
          <li
            v-for="item in navItems"
            :key="item.path"
            :class="['mobile-nav-item', { 'is-active': isNavActive(item.path) }]"
            @click="handleSelect(item.path)"
          >
            {{ item.label }}
          </li>
        </ul>
      </div>
    </transition>
  </header>
</template>

<script setup>
/** 全站页头提供导航、搜索和账号菜单。无 Props 或 Emits，通过路由和登录事件同步状态。 */
import { accountStorage } from '@/utils/session'
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Icon } from './ui'
import BrandLogo from './BrandLogo.vue'
import { Message } from '@/utils/message'
import { clearAuthSession, hasActiveSession } from '@/router/inquiryReturn'
import { readCachedAvatar } from '@/utils/avatar'

const router = useRouter()
const route = useRoute()

const searchQuery = ref('')
const dropdownVisible = ref(false)
const mobileMenuOpen = ref(false)
const isScrolled = ref(false)
const logoLoadFailed = ref(false)
const compactSearch = ref(false)
let compactSearchQuery = null

const isLoggedIn = ref(hasActiveSession())
const username = ref(accountStorage.getItem('username') || '旅行家')
const userAvatar = ref('')
const avatarBroken = ref(false)

const navItems = [
  { path: '/', label: '首页' },
  { path: '/destinations', label: '目的地' },
  { path: '/tours', label: '精选线路' },
  { path: '/about', label: '关于我们' },
  { path: '/contact', label: '联系我们' }
]

const avatarInitial = computed(() => {
  const name = (username.value || '旅').trim()
  return name.charAt(0).toUpperCase()
})

const syncAuthState = () => {
  isLoggedIn.value = hasActiveSession()
  username.value = accountStorage.getItem('username') || '旅行家'
  const avatar = isLoggedIn.value ? readCachedAvatar(username.value) : ''
  if (avatar !== userAvatar.value) avatarBroken.value = false
  userAvatar.value = avatar
}

const searchPlaceholder = computed(() => (compactSearch.value ? '搜索目的地或线路...' : '搜索目的地、主题或线路...'))

const syncCompactSearch = (event) => {
  compactSearch.value = event.matches
}

const isNavActive = (path) => {
  if (path === '/') return route.path === '/'
  if (path === '/destinations') return route.path.startsWith('/destination')
  if (path === '/tours') return route.path.startsWith('/tour')
  return route.path === path
}

const vClickOutside = {
  mounted(el, binding) {
    el._clickOutside = (event) => {
      if (!(el === event.target || el.contains(event.target))) {
        binding.value()
      }
    }
    document.addEventListener('click', el._clickOutside)
  },
  unmounted(el) {
    document.removeEventListener('click', el._clickOutside)
  }
}

const handleLogoError = () => {
  logoLoadFailed.value = true
}

const handleSelect = (path) => {
  mobileMenuOpen.value = false
  router.push(path)
}

const handleSearch = () => {
  const q = searchQuery.value.trim()
  mobileMenuOpen.value = false
  router.push({
    path: '/tours',
    query: q ? { q } : {}
  })
}

const toggleDropdown = () => {
  dropdownVisible.value = !dropdownVisible.value
}

const closeDropdown = () => {
  dropdownVisible.value = false
}

const handleUserCommand = (command) => {
  closeDropdown()
  switch (command) {
    case 'profile':
      router.push({ path: '/profile', query: { tab: 'profile' } })
      break
    case 'orders':
      router.push({ path: '/profile', query: { tab: 'orders' } })
      break
    case 'inquiries':
      router.push({ path: '/profile', query: { tab: 'inquiries' } })
      break
    case 'favorites':
      router.push({ path: '/profile', query: { tab: 'favorites' } })
      break
    case 'logout':
      clearAuthSession()
      syncAuthState()
      Message.success('已退出登录')
      if (route.meta?.requiresAuth) {
        router.push('/')
      }
      break
  }
}

const handleScroll = () => {
  isScrolled.value = window.scrollY > 12
}

watch(
  () => route.fullPath,
  () => {
    syncAuthState()
    closeDropdown()
    mobileMenuOpen.value = false
    if (route.path === '/tours') {
      searchQuery.value = typeof route.query.q === 'string' ? route.query.q : ''
    }
  },
  { immediate: true }
)

onMounted(() => {
  if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
    compactSearchQuery = window.matchMedia('(max-width: 1120px)')
    compactSearch.value = compactSearchQuery.matches
    if (compactSearchQuery.addEventListener) compactSearchQuery.addEventListener('change', syncCompactSearch)
    else compactSearchQuery.addListener(syncCompactSearch)
  }
  window.addEventListener('storage', syncAuthState)
  window.addEventListener('auth-changed', syncAuthState)
  window.addEventListener('scroll', handleScroll, { passive: true })
  handleScroll()
})

onUnmounted(() => {
  if (compactSearchQuery) {
    if (compactSearchQuery.removeEventListener) compactSearchQuery.removeEventListener('change', syncCompactSearch)
    else compactSearchQuery.removeListener(syncCompactSearch)
  }
  window.removeEventListener('storage', syncAuthState)
  window.removeEventListener('auth-changed', syncAuthState)
  window.removeEventListener('scroll', handleScroll)
})
</script>

<style scoped>
.main-header {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: var(--z-header, 1000);
  height: var(--header-height, 70px);
  background: rgba(250, 249, 246, 0.94);
  backdrop-filter: blur(12px);
  -webkit-backdrop-filter: blur(12px);
  border-bottom: 1px solid #e6e2d8;
  transition: background 0.2s ease;
}

.main-header.is-scrolled {
  background: rgba(250, 249, 246, 0.98);
  box-shadow: 0 2px 10px rgba(28, 27, 24, 0.05);
}

.header-container {
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 24px;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
}

.brand-link {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.logo-img {
  height: 44px;
  width: auto;
  display: block;
}

.brand-fallback {
  font-size: 1.15rem;
  font-weight: 800;
  letter-spacing: -0.02em;
  color: var(--brand-primary);
}

/* 导航 */
.nav-menu {
  flex: 1;
  display: flex;
  justify-content: center;
}

.nav-list {
  display: flex;
  list-style: none;
  gap: 6px;
}

.nav-item {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 8px 16px;
  border-radius: var(--radius-pill);
  font-size: 0.94rem;
  font-weight: 500;
  color: var(--text-regular);
  cursor: pointer;
  transition: all 0.2s var(--ease-out);
  white-space: nowrap;
}

.nav-item:hover {
  color: var(--brand-primary);
  background: var(--brand-primary-soft);
}

.nav-item.is-active {
  color: var(--brand-primary);
  background: var(--brand-primary-soft);
  font-weight: 600;
}

/* 右侧操作区 */
.header-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.global-search {
  display: flex;
  align-items: center;
  background: #ffffff;
  border: 1px solid #d8d3c8;
  border-radius: 6px;
  padding: 3px 3px 3px 10px;
  width: 248px;
  min-height: 44px;
  transition: border-color 0.2s ease, width 0.2s ease;
}

.global-search:focus-within {
  border-color: #1b4332;
  width: 280px;
}

.search-icon {
  color: var(--text-muted);
  margin-right: 8px;
}

.search-input {
  flex: 1;
  min-width: 0;
  border: none;
  background: transparent;
  outline: none;
  font-size: 0.86rem;
  color: var(--text-primary);
}

.search-input::placeholder {
  color: var(--text-muted);
}

.search-submit {
  border: none;
  background: #1b4332;
  color: #faf9f6;
  font-size: 0.8rem;
  font-weight: 500;
  min-height: 36px;
  padding: 6px 12px;
  border-radius: 4px;
  cursor: pointer;
  white-space: nowrap;
}

.search-submit:hover {
  background: #2d6a4f;
}

.auth-buttons {
  display: flex;
  align-items: center;
  gap: 8px;
}

.auth-login-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  border: 1px solid #d8d3c8;
  background: #ffffff;
  color: var(--text-regular);
  padding: 7px 14px;
  border-radius: 6px;
  font-size: 0.86rem;
  font-weight: 500;
  cursor: pointer;
}

.auth-login-btn:hover {
  border-color: #1b4332;
  color: #1b4332;
}

.auth-register-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  min-width: 44px;
  border: none;
  background: #1b4332;
  color: #faf9f6;
  padding: 8px 16px;
  border-radius: 6px;
  font-size: 0.86rem;
  font-weight: 500;
  cursor: pointer;
}

.auth-register-btn:hover {
  background: #2d6a4f;
}

/* 用户下拉 */
.user-menu {
  position: relative;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 5px 12px 5px 6px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-light);
  background: #fff;
  cursor: pointer;
  transition: all 0.2s;
}

.user-trigger:hover {
  border-color: var(--brand-primary);
  background: var(--brand-primary-soft);
}

.user-avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  background: var(--brand-gradient);
  color: #fff;
  font-weight: 700;
  font-size: 0.85rem;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.username {
  font-size: 0.88rem;
  font-weight: 600;
  color: var(--text-primary);
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chevron {
  color: var(--text-muted);
  transition: transform 0.2s;
}

.chevron.is-open {
  transform: rotate(180deg);
}

.dropdown-menu {
  position: absolute;
  top: calc(100% + 10px);
  right: 0;
  min-width: 168px;
  background: #fff;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-lg);
  list-style: none;
  padding: 6px;
  z-index: 1002;
}

.dropdown-item {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 44px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  color: var(--text-regular);
  font-size: 0.9rem;
  cursor: pointer;
  transition: all 0.15s;
}

.dropdown-item:hover {
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
}

.dropdown-item.is-divided {
  border-top: 1px solid var(--border-lighter);
  margin-top: 6px;
  padding-top: 12px;
  border-radius: 0 0 var(--radius-sm) var(--radius-sm);
}

.dropdown-item.is-danger:hover {
  background: #fef2f2;
  color: var(--danger-color);
}

.dropdown-enter-active,
.dropdown-leave-active {
  transition: all 0.18s var(--ease-out);
}

.dropdown-enter-from,
.dropdown-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

/* 移动端 */
.mobile-toggle {
  display: none;
  border: 1px solid var(--border-light);
  background: #fff;
  color: var(--text-primary);
  width: 44px;
  height: 44px;
  min-width: 44px;
  min-height: 44px;
  border-radius: var(--radius-sm);
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.mobile-drawer {
  background: #fff;
  border-bottom: 1px solid var(--border-light);
  padding: 14px 20px 18px;
  box-shadow: var(--shadow-md);
}

.mobile-search {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
}

.mobile-search input {
  flex: 1;
  min-width: 0;
  min-height: 44px;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-pill);
  padding: 8px 14px;
  outline: none;
}

.mobile-search button {
  border: none;
  background: var(--brand-gradient);
  color: #fff;
  min-height: 44px;
  min-width: 44px;
  padding: 8px 16px;
  border-radius: var(--radius-pill);
  font-weight: 600;
}

.mobile-nav-list {
  list-style: none;
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px;
}

.mobile-nav-item {
  display: flex;
  align-items: center;
  min-height: 44px;
  padding: 10px 14px;
  border-radius: var(--radius-sm);
  background: var(--bg-page);
  color: var(--text-regular);
  font-weight: 500;
  cursor: pointer;
}

.mobile-nav-item.is-active {
  background: var(--brand-primary-soft);
  color: var(--brand-primary);
}

@media (max-width: 1120px) {
  .global-search {
    width: 208px;
  }
  .global-search:focus-within {
    width: 224px;
  }
  .search-input {
    font-size: 0.82rem;
  }
  .search-submit {
    padding: 6px 9px;
  }
  .nav-item {
    padding: 8px 10px;
    font-size: 0.9rem;
  }
}

@media (max-width: 1000px) {
  .nav-menu,
  .global-search {
    display: none;
  }
  .mobile-toggle {
    display: inline-flex;
  }
}

@media (max-width: 480px) {
  .header-container {
    padding: 0 14px;
  }
  .logo-img {
    height: 36px;
  }
  .username {
    display: none;
  }
}
</style>
