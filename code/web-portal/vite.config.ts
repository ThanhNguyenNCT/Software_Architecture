
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
  ],
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        secure: false,
      },
      // /panel đọc health của backend và SSE/config của turnstile-mock (giống proxy nginx trong infra).
      '/actuator/health': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '^/gates/': {
        target: 'http://localhost:8081',
        changeOrigin: true,
      },
    },
  },
})
