import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5174,
    strictPort: true,
    proxy: {
      "/v1": "http://127.0.0.1:8081",
      "/health": "http://127.0.0.1:8081",
    },
  },
})
