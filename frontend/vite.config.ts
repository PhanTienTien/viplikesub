import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// Backend mặc định :8080; E2E trỏ sang cổng khác qua biến môi trường VITE_API_TARGET.
const apiTarget = process.env.VITE_API_TARGET ?? 'http://localhost:8080'
// Có '/' cuối: '/api' trần sẽ nuốt luôn trang /api-docs.
const proxy = { '/api/': { target: apiTarget, changeOrigin: false } }

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: { port: 5173, proxy },
  preview: { port: 4173, proxy },
})
