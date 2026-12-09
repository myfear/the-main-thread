import http from 'node:http';
import fs from 'node:fs/promises';
const root = new URL('./', import.meta.url);
const allowed = /^\/(?:before|site|practice)\/(?:[a-z-]+\.(?:html|css|js))?$/;
const types = {html:'text/html',css:'text/css',js:'text/javascript'};
export function serve(port = 4173) {
  const server = http.createServer(async (req, res) => {
    const path = req.url.split('?')[0];
    if (path === '/') { res.writeHead(302,{Location:'/site/'}).end(); return; }
    if (!allowed.test(path) || !['HEAD','GET'].includes(req.method)) {res.writeHead(404).end(); return;}
    const name = path.endsWith('/') ? path + 'index.html' : path;
    try {
      const body = await fs.readFile(new URL(name.slice(1),root));
      res.writeHead(200,{'Content-Type':types[name.split('.').at(-1)]+'; charset=utf-8'});
      res.end(req.method === 'HEAD' ? undefined : body);
    } catch {res.writeHead(404).end();}
  });
  return new Promise((resolve,reject) => {
    server.once('error',reject); server.listen(port,'127.0.0.1',() => resolve(server));
  });
}
if (process.argv[1] && new URL('file://' + process.argv[1]).href === import.meta.url) {
  const server = await serve(Number(process.argv[2] ?? 4173));
  console.log('Relaybook: http://127.0.0.1:' + server.address().port);
}
