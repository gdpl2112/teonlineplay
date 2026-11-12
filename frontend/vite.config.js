import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
    plugins: [vue()],
    build: {
        outDir: '../src/main/resources/static',
        emptyOutDir: true
    },
    preview: {
        // 允许通过 frp 内网穿透域名访问开发服务器（Vite 5.4.12+ 的 Host 校验白名单）
        allowedHosts: ['klopingvv.kr.frps.uk'],
        host: '0.0.0.0',
        port: 10201,
        proxy: {
            '/api': 'http://127.0.0.1:8080'
        }
    },
    server: {
        // 允许通过 frp 内网穿透域名访问开发服务器（Vite 5.4.12+ 的 Host 校验白名单）
        allowedHosts: ['klopingvv.kr.frps.uk'],
        host: '0.0.0.0',
        port: 10201,
        proxy: {
            '/api': 'http://127.0.0.1:8080'
        }
    }
})