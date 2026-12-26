// Cloudflare Worker: serves index.html from GitHub (so updates = git push) + iOS PDF download endpoint.
const SRC = 'https://raw.githubusercontent.com/arthurvaverko/docscan-studio/main/index.html';
const SEC = {
  'X-Content-Type-Options': 'nosniff', 'Referrer-Policy': 'no-referrer',
  'Permissions-Policy': 'camera=(self)',
  'Content-Security-Policy': "default-src 'self'; img-src 'self' blob: data:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; connect-src 'self' blob: data:; form-action 'self'; frame-ancestors 'none'",
};
export default {
  async fetch(req) {
    const u = new URL(req.url);
    if (u.pathname === '/api/health') return Response.json({ ok: true, app: 'docscan-studio', version: '3.0.0' });
    if (u.pathname.startsWith('/api/download') && req.method === 'POST') {
      const fd = await req.formData();
      let name = decodeURIComponent(u.pathname.split('/')[3] || '') || String(fd.get('name') || 'scan.pdf');
      name = name.replace(/[^\w.\- ]+/g, '_'); if (!/\.pdf$/i.test(name)) name += '.pdf';
      let body; const f = fd.get('file'), b64 = fd.get('b64');
      if (f && typeof f !== 'string') body = await f.arrayBuffer();
      else if (b64) body = Uint8Array.from(atob(String(b64)), (c) => c.charCodeAt(0));
      else return new Response('missing file', { status: 400 });
      return new Response(body, { headers: {
        'Content-Type': 'application/octet-stream',
        'Content-Disposition': `attachment; filename="${name}"; filename*=UTF-8''${encodeURIComponent(name)}`,
        'Content-Length': String(body.byteLength), 'Cache-Control': 'no-store' } });
    }
    if (u.pathname === '/' || u.pathname === '/index.html') {
      const r = await fetch(SRC, { cf: { cacheTtl: 60, cacheEverything: true } });
      if (!r.ok) return new Response('upstream error', { status: 502 });
      return new Response(r.body, { headers: { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'public, max-age=60', ...SEC } });
    }
    return new Response('Not found', { status: 404 });
  },
};
