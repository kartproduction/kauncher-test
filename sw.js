// Kauncher offline cache.
// Whenever you change any app file, raise the version below (kauncher-v2 -> kauncher-v2) so phones fetch the new files.
const C='kauncher-v2',F=['./','index.html','manifest.webmanifest','icon-192.png','icon-512.png'];
// The web version loads Tailwind and the fonts from the internet. Keep a copy after the first visit so it also works offline.
const CDN=/^https:\/\/(cdn\.tailwindcss\.com|fonts\.googleapis\.com|fonts\.gstatic\.com|unpkg\.com)\//;
self.addEventListener('install',e=>{e.waitUntil(caches.open(C).then(c=>Promise.all(F.map(u=>c.add(u).catch(()=>{})))));self.skipWaiting()});
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(x=>x!==C).map(x=>caches.delete(x)))).then(()=>clients.claim())));
self.addEventListener('fetch',e=>{
  const r=e.request;
  if(r.method!=='GET')return;
  if(CDN.test(r.url)){
    // show the saved copy straight away, and refresh it in the background
    e.respondWith(caches.open(C).then(c=>c.match(r).then(m=>{
      const net=fetch(r).then(res=>{if(res&&(res.status===200||res.type==='opaque'))c.put(r,res.clone());return res}).catch(()=>m);
      return m||net})));
    return}
  if(new URL(r.url).origin!==location.origin)return;
  // our own files: newest version first, saved copy when offline
  e.respondWith(fetch(r).then(res=>{
    if(res&&res.status===200){const cp=res.clone();caches.open(C).then(c=>c.put(r,cp)).catch(()=>{})}
    return res;
  }).catch(()=>caches.match(r).then(m=>m||(r.mode==='navigate'?caches.match('index.html'):undefined))));
});
