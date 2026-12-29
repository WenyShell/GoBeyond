const { defineConfig } = require('@vue/cli-service')
const http = require('http')
const path = require('path')

// 复用 Keep-Alive 连接池并直指 IPv4 回环地址，避免冷启动并发代理 /images 与 /api 时因
// localhost IPv6/IPv4 竞态或短连接耗尽导致的偶发超时与 0 字节响应。
const backendProxyAgent = new http.Agent({
  keepAlive: true,
  keepAliveMsecs: 10000,
  maxSockets: 64,
  maxFreeSockets: 16
})

const backendProxyTarget = process.env.VUE_APP_PROXY_TARGET || 'http://127.0.0.1:8082'

module.exports = defineConfig({
  transpileDependencies: true,
  
  // 开发服务器配置
  devServer: {
    port: 8081,
    // SSE should reach the browser as it is written, without gzip buffering.
    compress: false,
    open: true,
    client: {
      overlay: {
        warnings: false,
        errors: false
      }
    },
    proxy: {
      '/api': {
        target: backendProxyTarget,
        changeOrigin: true,
        agent: backendProxyAgent,
        proxyTimeout: 30000,
        timeout: 30000
        // 保持 /api 前缀，不做 pathRewrite
      },
      '/images': {
        target: backendProxyTarget,
        changeOrigin: true,
        agent: backendProxyAgent,
        proxyTimeout: 30000,
        timeout: 30000
        // 保持 /images 前缀，不做 pathRewrite
      }
    },
    hot: true
  },
  
  // 配置路径别名
  configureWebpack: {
    resolve: {
      alias: {
        '@': path.resolve(__dirname, 'src/'),
        'components': path.resolve(__dirname, 'src/components/'),
        'views': path.resolve(__dirname, 'src/views/'),
        'assets': path.resolve(__dirname, 'src/assets/'),
        'api': path.resolve(__dirname, 'src/api/')
      }
    },
    performance: {
      hints: false
    }
  },
  
  // 链式配置
  chainWebpack: config => {
    // 禁用性能提示
    config.performance.hints(false)
    
    // 优化构建
    config.optimization.splitChunks({
      chunks: 'all',
      cacheGroups: {
        vendor: {
          name: 'vendor',
          test: /[\\/]node_modules[\\/]/,
          priority: 10
        }
      }
    })
  },
  
  // 生产环境配置
  productionSourceMap: false,
  
  // CSS相关配置
  css: {
    extract: false,
    loaderOptions: {
      css: {
        url: false
      }
    }
  }
})