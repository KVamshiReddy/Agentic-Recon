/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { mockAuth } from './mock-auth.ts'

// During development (`npm run dev`) the UI runs on :5173 and forwards API
// calls to the Spring Boot app on :8080. For the jar, Maven runs
// `npm run build` and the output is served by Spring Boot itself.
export default defineConfig({
  // mockAuth only does something under `npm run dev` with MOCK_AUTH=1 (see mock-auth.ts).
  plugins: [react(), tailwindcss(), mockAuth()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://127.0.0.1:8080',
      '/v3/api-docs': 'http://127.0.0.1:8080',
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
