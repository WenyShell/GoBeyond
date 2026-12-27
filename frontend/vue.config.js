const { defineConfig } = require('@vue/cli-service')
const path = require('path')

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
        target: 'http://localhost:8082',
        changeOrigin: true
        // 保持 /api 前缀，不做 pathRewrite
      },
      '/images': {
        target: 'http://localhost:8082',
        changeOrigin: true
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