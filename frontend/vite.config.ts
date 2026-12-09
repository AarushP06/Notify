import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => {
  // Only these public settings may be compiled into the browser, even if a local
  // environment accidentally contains other VITE_ variables.
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const publicNames = ['VITE_AUTH0_DOMAIN', 'VITE_AUTH0_CLIENT_ID', 'VITE_AUTH0_AUDIENCE']
  return {
    envPrefix: [],
    define: Object.fromEntries(publicNames.map(name => [
      `import.meta.env.${name}`, JSON.stringify(env[name] ?? ''),
    ])),
    plugins: [react()],
    server: {
      host: '127.0.0.1',
      port: 5173,
      strictPort: true,
      proxy: {
        // Default IDE backend; override to use the HTTPS Compose API.
        '/api': env.VITE_API_PROXY_TARGET || 'http://localhost:8080',
      },
    },
    test: {
      exclude: ['e2e/**', 'node_modules/**', 'dist/**'],
      coverage: {
        provider: 'v8',
        include: ['src/**/*.{ts,tsx}'],
        exclude: ['src/**/*.test.{ts,tsx}', 'src/test/**'],
        reporter: ['text', 'json-summary', 'html'],
      },
      environment: 'jsdom',
      setupFiles: './src/test/setup.ts',
      clearMocks: true,
      restoreMocks: true,
    },
  }
})
