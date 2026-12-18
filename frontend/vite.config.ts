/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// During development (`npm run dev`) the UI runs on :5173 and forwards API
// calls to the Spring Boot app on :8080 (or API_TARGET, e.g. http://127.0.0.1:18080
// when another copy already uses 8080). For the jar, Maven runs
// `npm run build` and the output is served by Spring Boot itself.
const apiTarget = process.env.API_TARGET ?? 'http://127.0.0.1:8080'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': apiTarget,
      '/v3/api-docs': apiTarget,
    },
  },
  build: {
    outDir: '../target/classes/static',
    emptyOutDir: true,
  },
  test: {
    include: ['src/**/*.test.ts'],
  },
})
