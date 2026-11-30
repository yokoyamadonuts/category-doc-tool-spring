import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { configDefaults } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: { '/api': 'http://localhost:18081' },
  },
  test: {
    environment: 'jsdom',
    // Stryker が作る作業用のコピーを拾わない
    exclude: [...configDefaults.exclude, '.stryker-tmp/**'],
    setupFiles: ['./src/test/setup.ts', './src/test/fastcheck.ts'],
  },
})
