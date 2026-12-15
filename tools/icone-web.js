// Converte ICON_SVG e PC_SVG della pagina web del gestionale in VectorDrawable Android + mappa Kotlin.
// uso (dalla cartella del repo):
//   node tools/icone-web.js ../CastelSafe/squadre/static/index.html app/src/main/res/drawable app/src/main/java/io/github/andreadp271/castelsafe/ui/EmergenzeIcone.kt
const fs = require('fs');
const path = require('path');
const [html, outDir, ktFile] = process.argv.slice(2);
const src = fs.readFileSync(html, 'utf8');

const blocco = src.match(/const ICON_SVG = (\{[\s\S]*?\n\});/)[1];
const ICON_SVG = new Function('return ' + blocco)();

const n = (v) => +(+v).toFixed(3);
function rectD(a) {
  const x = n(a.x || 0), y = n(a.y || 0), w = n(a.width), h = n(a.height), r = n(a.rx || 0);
  if (!r) return `M${x},${y}h${w}v${h}h${-w}z`;
  return `M${n(x + r)},${y}h${n(w - 2 * r)}a${r},${r} 0 0 1 ${r},${r}v${n(h - 2 * r)}a${r},${r} 0 0 1 ${-r},${r}h${n(-(w - 2 * r))}a${r},${r} 0 0 1 ${-r},${-r}v${n(-(h - 2 * r))}a${r},${r} 0 0 1 ${r},${-r}z`;
}
function circleD(a) {
  const cx = n(a.cx), cy = n(a.cy), r = n(a.r);
  return `M${n(cx - r)},${cy}a${r},${r} 0 1 0 ${2 * r},0a${r},${r} 0 1 0 ${-2 * r},0z`;
}
function attrs(s) {
  const o = {};
  for (const m of s.matchAll(/([\w-]+)="([^"]*)"/g)) o[m[1]] = m[2];
  return o;
}
/** Elementi SVG -> elenco di {d, attributi}. */
function elementi(svg) {
  const out = [];
  for (const m of svg.matchAll(/<(path|circle|rect|polygon)\b([^>]*?)\/?>/g)) {
    const a = attrs(m[2]);
    let d;
    if (m[1] === 'path') d = a.d;
    else if (m[1] === 'circle') d = circleD(a);
    else if (m[1] === 'rect') d = rectD(a);
    else d = 'M' + a.points.trim().split(/\s+/).join('L') + 'z';
    out.push({ d, a });
  }
  return out;
}

const tratto = (d) => `    <path
        android:pathData="${d}"
        android:fillColor="#00000000"
        android:strokeColor="#FF000000"
        android:strokeWidth="2.2"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />`;

const vd = (vp, corpo) => `<?xml version="1.0" encoding="utf-8"?>
<!-- Generato da squadre/static/index.html (ICON_SVG) di CastelSafe web: non modificare a mano. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="${vp}" android:viewportHeight="${vp}">
${corpo}
</vector>
`;

const nomi = [];
for (const [k, svg] of Object.entries(ICON_SVG)) {
  const corpo = elementi(svg).map((e) => tratto(e.d)).join('\n');
  fs.writeFileSync(path.join(outDir, `em_${k}.xml`), vd(24, corpo));
  nomi.push(k);
}

// sede COC: triangolo blu pieno con bordo bianco (colori propri, non va colorato)
const pc = src.match(/const PC_SVG = '([^']*)'/)[1];
const corpoPc = elementi(pc).map((e) => `    <path
        android:pathData="${e.d}"
        android:fillColor="${e.a.fill}"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="${e.a['stroke-width']}"
        android:strokeLineJoin="round" />`).join('\n');
fs.writeFileSync(path.join(outDir, 'em_sede_coc.xml'), vd(20, corpoPc));

fs.writeFileSync(ktFile, `package io.github.andreadp271.castelsafe.ui

import io.github.andreadp271.castelsafe.R

// Generato da squadre/static/index.html (ICON_SVG) di CastelSafe web: non modificare a mano.
/** Icone a tratto del gestionale web, per chiave (le chiavi delle postazioni sono quelle di server.py ICONE). */
internal val ICONE_EM: Map<String, Int> = mapOf(
${nomi.map((k) => `    "${k}" to R.drawable.em_${k},`).join('\n')}
)
`);
console.log(nomi.length + ' icone + em_sede_coc');
