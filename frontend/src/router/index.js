import { accountStorage } from '@/utils/session'
import { createRouter, createWebHistory } from 'vue-router'
import {
  bookingHash,
  clearAuthSession,
  hasActiveSession,
  inquiryHash,
  inquiryLogin,
  resolveSafeReturn
} from './inquiryReturn'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: {
      title: '登录 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/Register.vue'),
    meta: {
      title: '注册 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/forgot-password',
    name: 'ForgotPassword',
    component: () => import('@/views/ForgotPassword.vue'),
    meta: {
      title: '找回密码 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/',
    name: 'Home',
    component: () => import('@/views/Home.vue'),
    meta: {
      title: '首页 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/destinations',
    name: 'Destinations',
    component: () => import('@/views/Destinations.vue'),
    meta: {
      title: '热门目的地 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/tours',
    name: 'Tours',
    component: () => import('@/views/Tours.vue'),
    meta: {
      title: '精选旅游线路 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/about',
    name: 'About',
    component: () => import('@/views/About.vue'),
    meta: {
      title: '关于我们 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/contact',
    name: 'Contact',
    component: () => import('@/views/Contact.vue'),
    meta: {
      title: '联系我们 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/destination/:id',
    name: 'DestinationDetail',
    component: () => import('@/views/DestinationDetail.vue'),
    meta: {
      title: '目的地详情 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/tour/:id',
    name: 'TourDetail',
    component: () => import('@/views/TourDetail.vue'),
    meta: {
      title: '旅游线路详情 - GoBeyond去远方',
      requiresAuth: false
    }
  },
  {
    path: '/profile',
    name: 'Profile',
    component: () => import('@/views/Profile.vue'),
    meta: {
      title: '个人中心 - GoBeyond去远方',
      requiresAuth: true
    }
  }
]

const router = createRouter({
  history: createWebHistory(process.env.BASE_URL),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) {
      return savedPosition
    }
    if (to.hash === inquiryHash && document.getElementById('inquiry')) {
      return { el: inquiryHash, top: 90, behavior: 'smooth' }
    }
    if (to.hash === bookingHash && document.getElementById('booking')) {
      return { el: bookingHash, top: 90, behavior: 'smooth' }
    }
    return { top: 0 }
  }
})

// 路由守卫：公开页面允许未登录浏览，仅 /profile 等需登录页面校验有效会话
router.beforeEach((to, from, next) => {
  document.title = to.meta.title || 'GoBeyond去远方'

  const token = accountStorage.getItem('token')
  const isLoggedInFlag = accountStorage.getItem('isLoggedIn') === 'true'

  // 清理失效会话标记（有登录标记但无 token）
  if (isLoggedInFlag && !token) {
    clearAuthSession()
  }

  const loggedIn = hasActiveSession()
  const authEntry = to.name === 'Login' || to.name === 'Register'
  const returnTarget = authEntry ? resolveSafeReturn(router, to.query.redirect) : null

  if (to.meta.requiresAuth === true && !loggedIn) {
    clearAuthSession()
    next(inquiryLogin(router, to))
    return
  }

  if (loggedIn && authEntry) {
    next(returnTarget || '/')
    return
  }

  next()
})

window.addEventListener('auth-expired', () => {
  const route = router.currentRoute.value
  if (route.name !== 'Login') router.replace(inquiryLogin(router, route))
})

export default router
