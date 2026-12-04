import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// During development, API calls to /api go to the Spring Boot backend.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
