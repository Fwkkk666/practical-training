import { randomUUID } from 'node:crypto'
import type { ServerResponse } from 'node:http'
import vue from '@vitejs/plugin-vue'
import { defineConfig, loadEnv, type ProxyOptions } from 'vite'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxy: Record<string, ProxyOptions> = {
    '^/api(?:/|$)': {
      target: env.API_PROXY_TARGET || 'http://127.0.0.1:8081',
      configure(server) {
        server.on('error', (_error, _request, outgoing) => {
          const response = outgoing as ServerResponse
          if (typeof response.writeHead !== 'function' || response.headersSent) return
          const requestId = randomUUID()
          response.writeHead(503, {
            'Content-Type': 'application/json',
            'Cache-Control': 'no-store',
            'X-Request-Id': requestId,
          })
          response.end(JSON.stringify({
            code: 'UPSTREAM_UNAVAILABLE', message: '服务暂不可用', data: null, requestId,
          }))
        })
      },
    },
  }

  return {
    plugins: [vue()],
    server: { host: '127.0.0.1', port: 5173, strictPort: true, proxy },
    preview: { host: '127.0.0.1', port: 4173, strictPort: true, proxy },
  }
})
