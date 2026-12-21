import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import { query } from './catalog.mjs';
import { products, demoViewer } from './fixtures.mjs';

const assets = new Map([
  ['/', ['index.html', 'text/html']], ['/style.css', ['style.css', 'text/css']],
  ['/app.js', ['app.js', 'text/javascript']], ['/chart.js', ['chart.js', 'text/javascript']]
]);

export function createApp({ catalog = products, identify = () => demoViewer } = {}) {
  return createServer(async (req, res) => {
    res.setHeader('Cache-Control', 'private, no-store');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Content-Security-Policy', "default-src 'self'; style-src 'self' 'unsafe-inline'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'");
    const json = (status, body) => {
      res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify(body));
    };
    try {
      if (req.method !== 'GET') return json(405, { message: '仅支持查询' });
      const { pathname, searchParams } = new URL(req.url, 'http://localhost');
      const route = pathname.match(/^\/api\/products(?:\/([\w-]+))?$/);
      if (route) {
        const viewer = await identify(req);
        return json(200, query(catalog, viewer, route[1] ?? null, searchParams));
      }
      if (!assets.has(pathname)) return json(404, { message: '资源不存在' });
      const [file, type] = assets.get(pathname);
      const data = await readFile(new URL('./public/' + file, import.meta.url));
      res.writeHead(200, { 'Content-Type': type + '; charset=utf-8' });
      res.end(data);
    } catch (error) {
      if ([400, 401, 403, 404].includes(error.status)) return json(error.status, { message: error.message });
      console.error(error);
      json(500, { message: '暂时无法读取数据' });
    }
  });
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const server = createApp();
  server.listen(Number(process.env.PORT ?? 5175), '127.0.0.1', () => {
    console.log('客户产品专区 http://127.0.0.1:' + server.address().port);
  });
}
