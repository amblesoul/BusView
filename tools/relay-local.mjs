// Local test relay: the real Worker code (createApp + memoryStore) behind a plain Node http server.
// Usage: node tools/relay-local.mjs [port]   → http://127.0.0.1:8787
import http from 'node:http';
import { createApp } from '../worker/worker.js';
import { memoryStore } from '../worker/store.mjs';
const port = Number(process.argv[2] || 8787);
const app = createApp({ store: memoryStore(), github: { async findOpenIssueByTitle() { return null; }, async openIssue() { return { number: 0, url: '' }; }, async addComment() {} } });
http.createServer(async (req, res) => {
  try {
    const chunks = []; for await (const c of req) chunks.push(c);
    const body = Buffer.concat(chunks);
    const headers = {}; for (const [k, v] of Object.entries(req.headers)) headers[k] = Array.isArray(v) ? v.join(',') : v;
    headers['cf-connecting-ip'] = req.socket.remoteAddress;
    const r = await app.fetch(new Request('http://127.0.0.1' + req.url, { method: req.method, headers, body: ['GET', 'HEAD'].includes(req.method) ? undefined : body }), { GITHUB_TOKEN: 'local' });
    res.writeHead(r.status, Object.fromEntries(r.headers));
    res.end(Buffer.from(await r.arrayBuffer()));
    console.log(new Date().toISOString().slice(11, 19), req.method, req.url, r.status);
  } catch (e) { console.error(e); res.writeHead(500); res.end('{"error":"relay crashed"}'); }
}).listen(port, '127.0.0.1', () => console.log('relay-local listening on http://127.0.0.1:' + port));
