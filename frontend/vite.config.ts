import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// In dev, /api/* goes to the Spring Boot backend on :8080 (prefix stripped),
// so the browser sees one origin and the backend needs no CORS setup.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': {
        target: process.env.CT_API ?? 'http://localhost:8080',
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
    },
  },
})
