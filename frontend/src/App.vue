<template>
  <div id="app">
    <Header v-if="!isAuthPage" />
    <main class="page-container" :class="{ 'full-page': isAuthPage }">
      <router-view />
    </main>
    <Footer v-if="!isAuthPage" />

    <!-- 全站返回顶部悬浮按钮 -->
    <transition name="back-top-fade">
      <button
        v-if="!isAuthPage && showBackTop"
        type="button"
        class="global-back-top"
        aria-label="返回顶部"
        title="返回顶部"
        @click="scrollToTop"
      >
        <Icon name="arrow-up" :size="18" />
      </button>
    </transition>

    <!-- 全局 Spring AI 旅行智能助理 -->
    <AiAssistant v-if="!isAuthPage" />
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import Header from '@/components/Header.vue'
import Footer from '@/components/Footer.vue'
import AiAssistant from '@/components/AiAssistant.vue'
import { Icon } from '@/components/ui'

const route = useRoute()
const showBackTop = ref(false)

const isAuthPage = computed(() => {
  return ['/login', '/register', '/forgot-password'].includes(route.path)
})

const handleScroll = () => {
  showBackTop.value = window.scrollY > 320
}

const scrollToTop = () => {
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

onMounted(() => {
  window.addEventListener('scroll', handleScroll, { passive: true })
  handleScroll()
})

onUnmounted(() => {
  window.removeEventListener('scroll', handleScroll)
})
</script>

<style>
#app {
  color: var(--text-primary);
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

#app > .page-container {
  flex: 1;
}

.global-back-top {
  position: fixed;
  right: 28px;
  bottom: 96px;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: #ffffff;
  color: #1b4332;
  border: 1px solid #d8d3c8;
  box-shadow: 0 4px 12px rgba(28, 27, 24, 0.08);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 960;
  transition: transform 0.2s ease, background-color 0.2s ease, color 0.2s ease;
}

.global-back-top:hover {
  background: #1b4332;
  color: #faf9f6;
  border-color: #1b4332;
  transform: translateY(-2px);
}

.back-top-fade-enter-active,
.back-top-fade-leave-active {
  transition: opacity 0.25s ease, transform 0.25s ease;
}

.back-top-fade-enter-from,
.back-top-fade-leave-to {
  opacity: 0;
  transform: translateY(10px);
}

@media (max-width: 640px) {
  .global-back-top {
    right: 18px;
    bottom: 88px;
    width: 40px;
    height: 40px;
  }
}
</style>
