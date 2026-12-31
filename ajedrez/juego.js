// Pantalla: tablero, lecciones y partida contra la máquina.
{
  const $ = id => document.getElementById(id), M = Motor, tab = $('tab');
  const es = s => s.replace(/[KQRBN]/g, x => ({ K: 'R', Q: 'D', R: 'T', B: 'A', N: 'C' })[x]);
  const NOM = ['', 'peón', 'caballo', 'alfil', 'torre', 'dama', 'rey'];
  let juegoF = 't-'; const icono = (q, j = juegoF) => `<svg aria-hidden="true"><use href="#${j}${q > 0 ? 'w' : 'b'}${' PNBRQK'[Math.abs(q)]}"/></svg>`;
  const lee = (k, d) => { try { return JSON.parse(localStorage.getItem('ajedrez-' + k)) ?? d; } catch { return d; } };
  const guarda = (k, v) => { try { localStorage.setItem('ajedrez-' + k, JSON.stringify(v)); } catch { /* sin almacenamiento */ } };
  const quieto = matchMedia('(prefers-reduced-motion:reduce)');
  const hechas = new Set(lee('hechas', [])), ultima = lee('ultima', {});
  const VISTAS = { piezas: PIEZAS, aperturas: APERTURAS, tactica: TACTICA };
  const total = PIEZAS.length + APERTURAS.length + TACTICA.length;

  // Estado de lo que hay en pantalla. `turno` invalida tareas pendientes al cambiar de vista o deshacer.
  let vista = '', lec = null, pos = M.leer(), gira = false, sel = -1, dest = [], ult = [], pista = [], alSoltar = null, puede = () => false, turno = 0, marca = {}, colores = () => ({}), alElegir = () => {};
  const luego = (f, ms) => { const t = turno; setTimeout(() => { if (t === turno) f(); }, ms); };

  // ---------- Tablero ----------
  for (let i = 0; i < 64; i++) { const b = document.createElement('button'); b.type = 'button'; b.dataset.i = i; b.style.backgroundPosition = `${-(i * 53 % 320)}px ${-(i * 97 % 320)}px`; b.tabIndex = i === 60 ? 0 : -1; tab.append(b); }
  const cas = [...tab.children];
  const deI = i => gira ? (i >> 3) * 16 + 7 - (i & 7) : (7 - (i >> 3)) * 16 + (i & 7);
  const aI = s => gira ? (s >> 4) * 8 + 7 - (s & 7) : (7 - (s >> 4)) * 8 + (s & 7);
  const deB = b => deI(+b.dataset.i);

  function pinta() {
    const col = colores(), enJ = M.jaque(pos) ? pos.b.indexOf(6 * pos.t) : -1;
    cas.forEach((b, i) => {
      const s = deI(i), q = pos.b[s], d = dest.find(m => m.t === s);
      b.className = [((s >> 4) + (s & 7)) % 2 ? '' : 'o', puede(s) && 'mia', ult.includes(s) && 'ult', sel === s && 'sel', pista.includes(s) && 'pista', d && 'dest', d && (d.x || d.ep) && 'come', s === enJ && 'jq', d && col[s], marca[s]].filter(Boolean).join(' ');
      const coord = vista === 'piezas' && lec.tipo === 'casillas' ? '' : ((i & 7) === 0 ? `<i class="f">${(s >> 4) + 1}</i>` : '') + (i > 55 ? `<i class="c">${'abcdefgh'[s & 7]}</i>` : '');
      const h = coord + (q ? icono(q) : ''); if (b.h !== h) b.innerHTML = b.h = h;
      b.ariaLabel = M.nombre(s) + (q ? `, ${NOM[Math.abs(q)]} ${'blanc,negr'.split(',')[q > 0 ? 0 : 1]}${Math.abs(q) === 4 || Math.abs(q) === 5 ? 'a' : 'o'}` : '') + (d ? ', puedes ir aquí' : '');
    });
  }
  function anima(f, t) {
    if (quieto.matches) return; const v = cas[aI(t)].querySelector('svg'), a = cas[aI(f)].getBoundingClientRect(), b = cas[aI(t)].getBoundingClientRect();
    if (v) { cas[aI(t)].style.zIndex = 3; v.animate([{ transform: `translate(${a.left - b.left}px,${a.top - b.top}px)` }, { transform: 'none' }], { duration: 190, easing: 'ease-out' }).onfinish = () => { cas[aI(t)].style.zIndex = ''; }; }
  }
  const suelta = () => { sel = -1; dest = []; };
  function elige(s) { sel = s; dest = M.legales(pos).filter(m => m.f === s); }
  async function intenta(t, arrastrada) {
    let l = dest.filter(m => m.t === t); if (!l.length) return false; const mio = turno;
    if (l.length > 1) { const pr = await corona(); if (mio !== turno || !pr) { suelta(); pinta(); return true; } l = l.filter(m => m.pr === pr); }
    const m = l[0]; suelta(); pista = []; alSoltar(m, arrastrada); return true;
  }
  let cierraProm = () => {};
  function corona() {
    cierraProm(); return new Promise(ok => {
      const c = $('prom').lastElementChild; c.innerHTML = [5, 4, 3, 2].map(p => `<button type="button" data-p="${p}" aria-label="${NOM[p]}">${icono(p * pos.t)}</button>`).join('');
      cierraProm = v => { $('prom').hidden = true; cierraProm = () => {}; ok(v); };
      c.onclick = e => { const b = e.target.closest('button'); if (b) cierraProm(+b.dataset.p); }; $('prom').hidden = false; c.firstChild.focus({ preventScroll: true });
    });
  }
  $('prom').addEventListener('click', e => { if (e.target === $('prom')) cierraProm(0); });
  function toca(s) {
    if (vista === 'piezas' && lec.tipo === 'casillas') return tocaCasilla(s);
    if (sel >= 0 && dest.some(m => m.t === s)) return intenta(s);
    if (puede(s) && s !== sel) elige(s); else suelta(); pinta(); alElegir();
  }
  let arr = null, omite = false;
  const bajo = e => document.elementFromPoint(e.clientX, e.clientY)?.closest('#tab button');
  tab.addEventListener('pointerdown', e => {
    omite = false; const b = e.target.closest('button'); if (!b || e.button || arr) return; const s = deB(b); if (!puede(s)) return;
    b.releasePointerCapture?.(e.pointerId); arr = { s, x: e.clientX, y: e.clientY, id: e.pointerId, b, antes: sel === s };
  });
  addEventListener('pointermove', e => {
    if (!arr || e.pointerId !== arr.id) return;
    if (!arr.v) { if (Math.hypot(e.clientX - arr.x, e.clientY - arr.y) < 6) return; if (!puede(arr.s)) { arr = null; return; } elige(arr.s); pinta(); alElegir(); const w = arr.b.offsetWidth * 1.15, v = arr.v = document.createElement('div'); v.className = 'vuela'; v.style.cssText = `width:${w}px;height:${w}px`; v.innerHTML = icono(pos.b[arr.s]).replace('<svg', '<svg width="100%" height="100%"'); arr.w = w; document.body.append(v); arr.b.querySelector('svg').style.opacity = .3; }
    arr.v.style.left = e.clientX - arr.w / 2 + 'px'; arr.v.style.top = e.clientY - arr.w / 2 + 'px';
  });
  const finArr = (e, ok) => {
    if (!arr || e.pointerId !== arr.id) return; const a = arr; arr = null; if (!a.v) return; a.v.remove(); const g = a.b.querySelector('svg'); if (g) g.style.opacity = ''; omite = true; setTimeout(() => { omite = false; }, 50);
    const b = ok && bajo(e); if (sel !== a.s) return; if (!b) { suelta(); pinta(); alElegir(); return; } const s = deB(b); if (s !== a.s) intenta(s, true).then(x => { if (!x) { suelta(); pinta(); alElegir(); } });
  };
  addEventListener('pointerup', e => finArr(e, true)); addEventListener('pointercancel', e => finArr(e, false));
  tab.addEventListener('click', e => { const b = e.target.closest('button'); if (b && !omite) toca(deB(b)); });
  tab.addEventListener('keydown', e => {
    const d = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -8, ArrowDown: 8 }[e.key], i = +e.target.dataset?.i; if (!d) return; e.preventDefault();
    if (Math.abs(d) === 1 && (i & 7) + d >>> 0 > 7) return; const n = cas[i + d]; if (n) { cas.forEach(c => c.tabIndex = -1); n.tabIndex = 0; n.focus(); }
  });

  // ---------- Panel ----------
  function di(t, c = '', peq = '') { const m = $('msg'); m.className = c; m.textContent = t; if (peq) { const s = document.createElement('small'); s.textContent = peq; m.append(s); } }
  function botones(l) { $('bot').replaceChildren(...l.filter(Boolean).map(([t, f, pri, no]) => { const b = document.createElement('button'); b.type = 'button'; b.textContent = t; b.onclick = f; if (pri) b.className = 'pri'; b.disabled = !!no; return b; })); }
  function avance() { $('progreso').textContent = `${hechas.size} de ${total} lecciones`; }
  function logro() { hechas.add(vista + '-' + lec.id); guarda('hechas', [...hechas]); avance(); lista(); }
  function siguiente() {
    const l = VISTAS[vista], i = l.indexOf(lec); if (l[i + 1]) return ['Siguiente lección', () => abre(l[i + 1].id), 1];
    const v = { piezas: 'aperturas', aperturas: 'tactica', tactica: 'jugar' }[vista]; return ['Ir a ' + { aperturas: 'aperturas', tactica: 'táctica', jugar: 'jugar' }[v], () => { location.hash = v; }, 1];
  }
  function lista() {
    let g = ''; const c = $('lista'), x = c.scrollLeft;
    const F = { peon: 1, caballo: 2, alfil: 3, torre: 4, dama: 5, rey: 6 };
    c.innerHTML = (VISTAS[vista] || []).map(l => { const t = l.g || (vista === 'aperturas' && l.id !== 'reglas' ? (l.l === 'w' ? 'Con blancas' : 'Con negras') : ''), h = t && t !== g ? `<span>${t}</span>` : ''; g = t; return `${h}<button type="button" data-id="${l.id}" aria-pressed="${l === lec}" class="${hechas.has(vista + '-' + l.id) ? 'ok' : ''}">${F[l.id] ? icono(F[l.id]) : ''}${l.n}</button>`; }).join('');
    c.scrollLeft = x;
  }
  $('lista').onclick = e => { const b = e.target.closest('button'); if (b) abre(b.dataset.id); };
  function claves(k, t = 'Ideas clave') { $('claves').innerHTML = k?.length ? `<h3>${t}</h3><ul>${k.map(x => `<li>${x}</li>`).join('')}</ul>` : ''; }
  function limpia() { turno++; cierraProm(0); suelta(); ult = []; pista = []; marca = {}; puede = () => false; colores = () => ({}); alElegir = () => {}; $('explica').innerHTML = $('comidas').innerHTML = $('jugadas').innerHTML = ''; $('explica').onclick = $('jugadas').onclick = null; }
  function hace(m) { M.mover(pos, m); ult = [m.f, m.t]; }

  function abre(id) {
    limpia(); lec = VISTAS[vista].find(x => x.id === id) || VISTAS[vista][0]; ultima[vista] = lec.id; guarda('ultima', ultima); lista();
    const c = $('lista'), b = c.querySelector('[aria-pressed=true]'); if (b) c.scrollLeft = b.offsetLeft - c.offsetLeft - c.clientWidth / 2 + b.offsetWidth / 2;
    $('tit').textContent = lec.t || lec.n; $('valor').textContent = lec.v ? 'Vale ' + lec.v.replace('No tiene precio', 'la partida entera') : vista === 'aperturas' ? (lec.l === 'w' ? 'Juegas con blancas' : 'Juegas con negras') : ''; $('desc').textContent = lec.d; claves(lec.k, lec.tipo === 'reto' ? 'Cómo usarla con estrategia' : 'Ideas clave'); gira = lec.l === 'b';
    if (lec.tipo === 'casillas') casillas(); else if (lec.tipo === 'reto') reto(0); else linea(vista !== 'aperturas');
  }

  // ---------- Lección: nombres de casillas ----------
  let meta = 0, van = 0;
  function casillas() { pos = M.leer(); van = 0; nueva(); botones([['Girar tablero', () => { gira = !gira; marca = {}; pinta(); }], siguiente()]); }
  function nueva() { let s; do s = (Math.random() * 8 | 0) * 16 + (Math.random() * 8 | 0); while (s === meta); meta = s; marca = {}; di(`Toca la casilla ${M.nombre(meta)}`, '', `${van} de 8 seguidas`); pinta(); }
  function tocaCasilla(s) {
    if (Object.keys(marca).length) return; const ok = s === meta; marca = ok ? { [s]: 'bien' } : { [s]: 'mal', [meta]: 'bien' }; van = ok ? van + 1 : 0; pinta();
    if (van === 8) { logro(); van = 0; di('¡Ocho seguidas! Ya sabes leer el tablero.', 'bien'); return luego(nueva, 2600); }
    di(ok ? '¡Bien!' : `Esa es ${M.nombre(s)}. La ${M.nombre(meta)} quedó en verde.`, ok ? 'bien' : 'mal', `${van} de 8 seguidas`); luego(nueva, ok ? 600 : 1900);
  }

  // ---------- Lección: retos por ficha ----------
  function minimo(fen) {
    const cola = [[M.leer(fen), 0]], v = new Set(); for (const [p, n] of cola) { if (!p.b.some(z => z < 0)) return n; for (const m of M.legales(p)) { const z = M.copia(p); M.mover(z, m); z.t = 1; z.e = -1; const k = z.b.join(); if (!v.has(k)) { v.add(k); cola.push([z, n + 1]); } } }
  }
  function reto(n) {
    limpia(); pos = M.leer(lec.r[n]); let j = 0; const min = minimo(lec.r[n]), cuenta = () => `Reto ${n + 1} de ${lec.r.length}. Jugadas: ${j}. Mínimo posible: ${min}.`;
    puede = s => pos.b[s] > 0;
    di('Captura todos los peones negros. Ellos no se mueven.', '', cuenta());
    const bt = f => botones([['Reiniciar reto', () => reto(n), 0], n + 1 < lec.r.length ? ['Siguiente reto', () => reto(n + 1), f] : null, n > 0 ? ['Reto anterior', () => reto(n - 1)] : null, n + 1 === lec.r.length ? [siguiente()[0], siguiente()[1], f] : null]); bt(0);
    alSoltar = (m, a) => {
      hace(m); pos.t = 1; pos.e = -1; j++; pinta(); if (!a) anima(m.f, m.t); const q = pos.b.filter(z => z < 0).length;
      if (!q) { puede = () => false; if (n + 1 === lec.r.length) logro(); di(j === min ? '¡Perfecto! Lo hiciste en el mínimo de jugadas.' : `¡Logrado! Se puede en ${min}: inténtalo otra vez.`, 'bien', cuenta()); bt(1); return; }
      if (!M.legales(pos).length || lec.id === 'peon' && ![...pos.b.keys()].some(s => pos.b[s] < 0 && pos.b.some((z, f) => z === 1 && f >> 4 < s >> 4))) { puede = () => false; return di('Esos peones ya quedaron atrás, y el tuyo no se devuelve. Reinicia el reto.', 'mal', cuenta()); }
      di(m.x ? '¡Bien! Quedan ' + q + '.' : 'Sigue: captura los que faltan.', '', cuenta()); elige(m.t); pinta();
    };
    pinta();
  }

  // ---------- Lección: línea guiada (aperturas, táctica, reglas) ----------
  function linea(practica) {
    limpia(); const ms = lec.m.split(' '), yo = lec.l === 'w' ? 1 : -1; let i = 0, fallas = 0;
    const ap = vista === 'aperturas', num0 = M.leer(lec.fen).n;
    const pon = n => { turno++; suelta(); pista = []; pos = M.leer(lec.fen); ult = []; for (i = 0; i < n; i++) hace(M.buscar(pos, ms[i])); };
    const texto = () => (i && lec.x?.[i - 1]) || '';
    const jugs = () => { $('jugadas').innerHTML = ap || i ? ms.map((s, k) => practica && k >= i ? '' : (k % 2 ? '' : `<b>${num0 + k / 2}.</b>`) + `<span class="${k === i - 1 ? 'ya' : k >= i ? 'no' : ''}">${es(s)}</span>`).join('') : ''; };
    const desde = () => { partida.nueva(M.INICIO, yo, ms); location.hash = 'jugar'; };
    const estadoBot = () => {
      const fin = i === ms.length;
      if (!practica) botones([['Atrás', () => { pon(i - 1); ver(); }, 0, !i], [fin ? 'Volver a ver' : 'Siguiente jugada', () => { if (fin) { pon(0); ver(); } else avanza(); }, !fin], ['Practicarla', () => linea(true), fin], fin && ['Jugar desde aquí', desde]]);
      else botones([fin ? siguiente() : ['Pista', ayuda], fin ? null : ['Ver la jugada', () => { fallas = 9; const t = M.buscar(pos, ms[i]); if (pos.t === yo) juega(t); }], ['Reiniciar', () => linea(true)], ap && ['Ver explicación', () => linea(false)], ap && fin && ['Jugar desde aquí', desde]]);
    };
    const ver = () => { pinta(); di(texto() || 'Mira la línea jugada por jugada. Dale a «Siguiente jugada».', '', i ? `Jugada ${es(ms[i - 1])}, ${i % 2 ? 'blancas' : 'negras'}` : ''); jugs(); estadoBot(); };
    const avanza = () => { const m = M.buscar(pos, ms[i]); hace(m); i++; ver(); anima(m.f, m.t); };
    const ayuda = () => { if (pos.t !== yo) return; const m = M.buscar(pos, ms[i]); pista = pista.includes(m.f) ? [m.f, m.t] : [m.f]; suelta(); pinta(); di(pista.length > 1 ? `La jugada es ${es(ms[i])}.` : `Mueve ${[4, 5].includes(Math.abs(m.p)) ? 'la' : 'el'} ${NOM[Math.abs(m.p)]} de ${M.nombre(m.f)}.`, '', pista.length > 1 ? '' : 'Pide otra pista para ver a dónde va.'); };
    const listo = () => { puede = () => false; logro(); pinta(); di(texto() || '¡Muy bien!', 'bien', lec.f || (ap ? '¡Ya te la sabes! Pruébala en una partida.' : '')); jugs(); estadoBot(); };
    const juega = (m, a) => {
      const s = M.san(pos, m);
      if (s !== ms[i] && !(s.endsWith('#') && ms[ms.length - 1].endsWith('#'))) {
        fallas++; pinta(); return di(`${es(s)} no es la jugada que buscamos.`, 'mal', fallas > 1 ? 'Usa «Pista» si te trabas.' : 'Mira bien e inténtalo otra vez.');
      }
      const mate = s.endsWith('#'); hace(m); i++; if (mate) i = ms.length; pinta(); if (!a) anima(m.f, m.t); if (i === ms.length) return listo();
      di(texto() || '¡Bien!', 'bien'); jugs(); estadoBot(); luego(rival, 1100);
    };
    const rival = () => { const m = M.buscar(pos, ms[i]); hace(m); i++; pinta(); anima(m.f, m.t); if (i === ms.length) return listo(); di('Te toca.', '', `Tu rival jugó ${es(ms[i - 1])}. ${texto()}`); jugs(); estadoBot(); };
    // Qué hacer si el rival se sale de la línea.
    if (!practica && lec.si) {
      const base = M.leer(lec.fen), pre = lec.si.map(([n]) => { const p = M.copia(base); for (const s of ms.slice(0, n)) M.mover(p, M.buscar(p, s)); return p; });
      $('explica').innerHTML = `<h3>¿Y si el rival juega otra cosa?</h3><p>Tu respuesta depende de lo que él mueva. Toca un caso para verlo.</p><div class="ops">${lec.si.map(([n, a, b, t], k) => { const q = Explica.tras(pre[k], M.buscar(pre[k], a)); return `<button type="button" data-si="${k}"><strong>Si en vez de ${es(ms[n])} juega ${es(a)}, responde ${es(M.san(q, M.buscar(q, b)))}</strong><small>${t}</small></button>`; }).join('')}</div>`;
      $('explica').onclick = e => {
        const x = e.target.closest('[data-si]'); if (!x) return; const [n, a, b, t] = lec.si[x.dataset.si], sig = [...ms.slice(0, n), a, b]; pon(n); const m1 = M.buscar(pos, a); hace(m1); pinta(); anima(m1.f, m1.t); $('jugadas').innerHTML = '';
        di(`El rival se sale de la línea con ${es(a)}…`); botones([['Volver a la línea', () => linea(false)]]); if (innerWidth < 680) $('marco').scrollIntoView({ block: 'start' });
        luego(() => { const m2 = M.buscar(pos, b); hace(m2); pinta(); anima(m2.f, m2.t); di(`Tú respondes ${es(b)}.`, 'bien', t); botones([['Volver a la línea', () => linea(false), 1], ['Jugar desde aquí', () => { partida.nueva(M.INICIO, yo, sig); location.hash = 'jugar'; }]]); }, 1300);
      };
    }
    pon(0); if (!practica) { ver(); return; }
    puede = s => i < ms.length && pos.t === yo && pos.b[s] * yo > 0; alSoltar = juega; pinta(); jugs(); estadoBot();
    di(ap ? 'Juega la línea sin mirar.' : 'Te toca: encuentra la jugada.', '', yo > 0 ? 'Juegas con blancas.' : 'Juegas con negras. Las blancas empiezan.'); if (pos.t !== yo) luego(rival, 900);
  }

  // ---------- Partida ----------
  const X = Explica, may = s => s[0].toUpperCase() + s.slice(1);
  const partida = {
    g: { ayuda: 2, ...(lee('partida', null) || { fen: M.INICIO, yo: 1, nivel: 0, s: [] }) },
    nueva(fen, yo, s = []) { this.g = { ...this.g, fen, yo, s: [...s] }; this.guarda(); },
    guarda() { guarda('partida', this.g); }
  };
  const items = (r, max = 4) => '<ul>' + r.si.slice(0, max).map(t => `<li>${t}</li>`).join('') + r.no.slice(0, 2).map(t => `<li class="ojo">${t}</li>`).join('') + '</ul>';
  const sello = n => `<em class="n${n[0]}">${may(n[1])}</em>`;
  const abrePartida = () => {
    limpia(); lec = null; lista(); const G = partida.g, casos = []; let claves3 = [], hist = [], consejo = null, tabla = null, rep = -1;
    // casos[k] = {p: posición antes de la jugada k, m: la jugada}
    const rehace = () => { casos.length = 0; pos = M.leer(G.fen); claves3 = [M.fen(pos, 1)]; ult = []; for (const s of G.s) { const m = M.buscar(pos, s); casos.push({ p: M.copia(pos), m }); hace(m); claves3.push(M.fen(pos, 1)); } };
    try { rehace(); } catch { G.s = []; G.fen = M.INICIO; rehace(); }
    hist = G.s; gira = G.yo < 0; $('nivel').value = G.nivel; $('color').value = G.yo; $('ayuda').value = G.ayuda;
    const pt = PARTIDAS.findIndex(x => x[1] === G.fen); $('tipo').value = Math.max(0, pt);
    $('tit').textContent = 'Juega contra la máquina'; $('valor').textContent = ''; $('desc').textContent = PARTIDAS[pt]?.[2] || '';
    claves(['¿Qué amenaza la última jugada del rival?', '¿Tengo alguna pieza sin defensa?', '¿Hay algún jaque, captura o amenaza que me sirva?', 'Si muevo aquí, ¿qué me puede responder?'], 'Antes de mover, pregúntate');
    const fin = () => M.estado(pos, claves3), quien = k => M.leer(G.fen).t * (k % 2 ? -1 : 1);
    const analiza = (p, ms = 700) => M.pensar(p, { prof: 3, ms, exacto: true });
    const busca = (l, m) => l.find(x => x.m.f === m.f && x.m.t === m.t && x.m.pr === m.pr);
    const previa = k => casos[k - 1]?.m;

    // Explica la jugada k ya hecha. Si es de la persona, la califica contra la mejor.
    function cuenta(k) {
      const { p, m } = casos[k], s = es(M.san(p, m)), r = X.jugada(p, m, G.yo, previa(k)), mia = quien(k) === G.yo;
      if (!mia) return `<h3>Por qué la máquina jugó ${s}</h3>${items(r)}`;
      const l = casos[k].l ||= analiza(p, 450), x = busca(l, m), n = l.length > 1 ? X.nota(l[0].v, x.v) : ['a', 'la única']; casos[k].n = n; let h = `<h3>Tu jugada ${s} ${sello(n)}</h3>${items(r)}`;
      if (n[0] !== 'a') h += `<p>Era mejor <b>${es(M.san(p, l[0].m))}</b>: ${X.jugada(p, l[0].m, G.yo, previa(k)).si.slice(0, 2).join(' ')}</p>`;
      return h;
    }
    // Las opciones de la persona en la posición actual.
    function opciones() {
      if (!tabla) return '<h3>Qué puedes hacer ahora</h3><p>Analizando tus opciones…</p>';
      if (sel >= 0) {
        const l = tabla.filter(x => x.m.f === sel && (!x.m.pr || x.m.pr === 5)), q = Math.abs(pos.b[sel]), nom = `de tu ${NOM[q]} de ${M.nombre(sel)}`;
        return `<h3>Opciones ${nom}</h3>` + (l.length ? `<p class="tip">En el tablero: verde es buena, amarillo se puede, rojo te perjudica.</p><div class="ops">${l.map(x => ficha(x, 2)).join('')}</div>` : '<p>Esta ficha no tiene jugadas legales ahora: está bloqueada, clavada o hay que atender un jaque.</p>');
      }
      const l = tabla.filter((x, i) => i < 3 && (i === 0 || X.nota(tabla[0].v, x.v)[0] !== 'c'));
      return `<h3>Qué puedes hacer ahora</h3><p>${X.balance(tabla[0].v)} ${l.length > 1 ? 'Estas son tus mejores ideas' : 'Esta es la jugada que resuelve'}; toca una para verla en el tablero.</p><div class="ops">${l.map(x => ficha(x, 3, true)).join('')}</div><p class="tip">Toca cualquiera de tus fichas y te explico cada casilla a la que puede ir.</p>`;
    }
    function ficha(x, max, resp) {
      const r = x.r ||= X.jugada(pos, x.m, G.yo, previa(casos.length), !resp), n = tabla.length > 1 ? X.nota(tabla[0].v, x.v) : ['a', 'la única']; let sig = ''; if (x !== tabla[0] && n[1] === 'la mejor') n[1] = 'igual de buena';
      if (resp) { const d = X.tras(pos, x.m); if (M.legales(d).length) { const c = x.c ||= M.pensar(d, { prof: 2, ms: 120 })[0].m, w = X.jugada(d, c, G.yo, x.m); sig = `<small>Si la juegas, espera ${es(M.san(d, c))}: ${(w.si[0] || w.no[0]).replace(/^./, z => z.toLowerCase())}</small>`; } }
      const malo = n[0] === 'c' && !r.no.length ? '<li class="ojo">Con la respuesta correcta, el rival saca ventaja.</li>' : '';
      return `<button type="button" data-m="${x.m.f},${x.m.t}"><strong>${es(M.san(pos, x.m))}</strong> ${sello(n)}${items(r, max).replace('</ul>', malo + '</ul>')}${sig}</button>`;
    }
    const explica = () => {
      const h = []; G.ayuda = +G.ayuda; const n = casos.length;
      if (rep >= 0) h.push(cuenta(rep));
      else if (G.ayuda) {
        if (n && quien(n - 1) !== G.yo) h.push(cuenta(n - 1));
        if (G.ayuda > 1 && pos.t === G.yo && !fin()) h.push(opciones());
        const mia = n && quien(n - 1) === G.yo ? n - 1 : n > 1 ? n - 2 : -1; if (mia >= 0) h.push(cuenta(mia));
      }
      $('explica').innerHTML = h.join('');
    };
    colores = () => { const r = {}; if (vista === 'jugar' && tabla && G.ayuda > 1 && rep < 0 && sel >= 0) for (const x of tabla) if (x.m.f === sel) r[x.m.t] ??= 'q' + X.nota(tabla[0].v, x.v)[0]; return r; };
    alElegir = () => { if (rep < 0 && G.ayuda > 1 && pos.t === G.yo) { explica(); } };
    $('explica').onclick = e => { const b = e.target.closest('[data-m]'); if (!b || rep >= 0) return; pista = b.dataset.m.split(',').map(Number); suelta(); pinta(); if (innerWidth < 680) $('marco').scrollIntoView({ block: 'start', behavior: quieto.matches ? 'auto' : 'smooth' }); };
    // Calcula las opciones después de pintar, para que la animación no se trabe.
    const prepara = () => { tabla = null; if (fin() || pos.t !== G.yo) return explica(); if (G.ayuda < 2) return explica(); explica(); luego(() => { tabla = analiza(pos); explica(); pinta(); }, 240); };

    const muestra = () => {
      pinta(); const e = fin();
      jugadas();
      const cta = c => { const r = [0, 0, 0, 0, 0, 0]; pos.b.forEach(q => { if (q * c > 0 && q * c < 6) r[q * c]++; }); return r; }, a = cta(G.yo), b = cta(-G.yo), ini = [0, 8, 2, 2, 2, 1], dif = [1, 3, 3, 5, 9].reduce((t, v, i) => t + (a[i + 1] - b[i + 1]) * v, 0);
      $('comidas').innerHTML = G.fen === M.INICIO ? [5, 4, 3, 2, 1].map(p => icono(-G.yo * p).repeat(Math.max(0, ini[p] - b[p]))).join('') + (dif ? `<span>${dif > 0 ? '+' : '−'}${Math.abs(dif)} punto${Math.abs(dif) === 1 ? '' : 's'}</span>` : '') : '';
      botones([['Pista', ayuda, 0, e || pos.t !== G.yo], ['Deshacer', atras, 0, !hist.some((_, k) => quien(k) === G.yo)], ['Repasar', () => repasa(hist.length - 1), 0, !hist.length], ['Girar', () => { gira = !gira; pinta(); }], ['Nueva partida', otra, !!e]]);
      if (e) { const gane = pos.t !== G.yo; di({ mate: gane ? '¡Jaque mate! Ganaste.' : 'Jaque mate. Esta vez ganó la máquina.', ahogado: 'Rey ahogado: tablas.', material: 'Tablas: no quedan piezas para dar mate.', 50: 'Tablas: 50 jugadas sin capturas ni peones.', repeticion: 'Tablas: la posición se repitió tres veces.' }[e], e === 'mate' ? (gane ? 'bien' : 'mal') : '', 'Dale a «Repasar» y mira jugada por jugada dónde cambió la partida.'); }
      return e;
    };
    const jugadas = () => {
      const act = rep >= 0 ? rep : hist.length - 1;
      $('jugadas').innerHTML = hist.map((s, k) => (k % 2 ? '' : `<b>${k / 2 + 1}.</b>`) + `<button type="button" data-k="${k}" class="${k === act ? 'ya' : ''}" aria-label="Repasar ${es(s)}">${es(s)}</button>`).join('');
      const y = $('jugadas').querySelector('.ya'), c = $('jugadas'); if (y) { c.scrollTop = y.offsetTop - c.offsetTop - 50; c.scrollLeft = y.offsetLeft - c.offsetLeft - c.clientWidth / 2; }
    };
    $('jugadas').onclick = e => { const b = e.target.closest('[data-k]'); if (b) repasa(+b.dataset.k); };
    function repasa(k) {
      if (rep < 0 && pos.t !== G.yo && !fin()) return; // la máquina está pensando
      turno++; cierraProm(0); rep = k; suelta(); pista = []; const { p, m } = casos[k]; pos = X.tras(p, m); ult = [m.f, m.t]; pinta(); jugadas(); explica();
      di(`Repaso: jugada ${es(hist[k])}`, '', `${quien(k) === G.yo ? 'La hiciste tú' : 'La hizo la máquina'}. ${k + 1} de ${hist.length}.`);
      botones([['Anterior', () => repasa(k - 1), 0, !k], ['Siguiente', () => repasa(k + 1), 0, k === hist.length - 1], ['Volver a la partida', abrePartida, 1]]);
    }
    const apunta = m => { const c = { p: M.copia(pos), m }; if (tabla) c.l = tabla; casos.push(c); tabla = null; hist.push(M.san(pos, m)); hace(m); claves3.push(M.fen(pos, 1)); partida.guarda(); };
    const apertura = () => { if (G.fen !== M.INICIO || !hist.length) return ''; let n = '', mejor = 1; for (const o of APERTURAS) { if (o.id === 'reglas' || o.id === 'pastor') continue; const w = o.m.split(' '); let c = 0; while (c < w.length && w[c] === hist[c]) c++; const min = { siciliana: 2, carokann: 2, francesa: 2, londres: 3, gambito: 3, india: 4 }[o.id] || 5; if (c >= min && c > mejor) { mejor = c; n = o.n; } } return n ? `Apertura: ${n}.` : ''; };
    // Resumen corto que queda pegado al tablero.
    function resumen(k) {
      cuenta(k); const { p, m, l, n } = casos[k], r = X.jugada(p, m, G.yo, previa(k));
      if (n[0] === 'c') return ['mal', `Ojo: ${es(M.san(p, m))} fue ${n[1] === 'error' ? 'un error' : n[1] === 'error grave' ? 'un error grave' : 'una oportunidad que ' + n[1].replace('deja', 'dejó')}. ${r.no[0] || ''}`, `Era mejor ${es(M.san(p, l[0].m))}. Puedes deshacer.`];
      if (n[0] === 'b') return ['', n[1] === 'jugable' ? 'Jugada aceptable.' : `Se puede, pero había algo mejor: ${es(M.san(p, l[0].m))}.`, ''];
      return ['bien', n[1] === 'la mejor' ? '¡Esa era la mejor jugada!' : n[1] === 'la única' ? 'Era la única jugada posible.' : '¡Muy buena jugada!', ''];
    }
    // «La máquina jugó d6: ataca con un peón…»
    const dicho = () => { const k = casos.length - 1; if (k < 0 || quien(k) === G.yo) return ''; const { p, m } = casos[k], x = X.jugada(p, m, G.yo, previa(k)); return `La máquina jugó ${es(M.san(p, m))}` + (G.ayuda && (x.si[0] || x.no[0]) ? ': ' + (x.si[0] || x.no[0]).replace(/^./, z => z.toLowerCase()) : '.'); };
    const maquina = () => {
      apunta(M.jugar(pos, +G.nivel)); const { m } = casos[casos.length - 1]; const e = muestra(); anima(m.f, m.t); const j = M.jaque(pos), c = consejo;
      if (!e) di(c ? c[1] : j ? '¡Estás en jaque! Protege tu rey.' : 'Te toca.', c ? c[0] : '', [c?.[2], dicho(), j && c ? 'Estás en jaque.' : '', apertura()].filter(Boolean).join(' ')); prepara();
    };
    const piensa = () => { di('La máquina está pensando…'); luego(maquina, 260); };
    alSoltar = (m, a) => { apunta(m); const e = muestra(); if (!a) anima(m.f, m.t); if (e) return explica(); di('La máquina está pensando…'); luego(() => { consejo = G.ayuda ? resumen(casos.length - 1) : null; explica(); luego(maquina, 30); }, 230); };
    puede = s => rep < 0 && pos.t === G.yo && pos.b[s] * G.yo > 0 && !fin();
    const atras = () => { do hist.pop(); while (hist.length && quien(hist.length) !== G.yo); partida.guarda(); abrePartida(); };
    const ayuda = () => { const m = (tabla || M.pensar(pos, { prof: 4, ms: 600 }))[0].m; pista = [m.f, m.t]; suelta(); pinta(); const r = X.jugada(pos, m, G.yo, previa(casos.length)); di(`Mira ${es(M.san(pos, m))}.`, '', r.si.slice(0, 2).join(' ')); };
    const otra = () => { partida.nueva(PARTIDAS[$('tipo').value][1], +$('color').value); abrePartida(); };
    $('color').onchange = $('tipo').onchange = () => { if (!hist.length) otra(); else di('Dale a «Nueva partida» para empezar con ese cambio.'); };
    $('nivel').onchange = e => { G.nivel = +e.target.value; partida.guarda(); };
    $('ayuda').onchange = e => { G.ayuda = +e.target.value; partida.guarda(); suelta(); if (rep < 0 && pos.t === G.yo) prepara(); else explica(); pinta(); };
    if (muestra()) explica(); else if (pos.t !== G.yo) piensa(); else { di('Te toca.', '', hist.length ? [dicho(), apertura()].filter(Boolean).join(' ') : 'Toca una ficha: te digo qué logra en cada casilla.'); prepara(); }
  };
  $('tipo').innerHTML = PARTIDAS.map((x, i) => `<option value="${i}">${x[0]}</option>`).join('');

  function ruta() {
    const v = location.hash.slice(1); vista = VISTAS[v] || v === 'jugar' ? v : 'piezas';
    document.querySelectorAll('nav a').forEach(a => a.hash === '#' + vista ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
    $('campos').hidden = vista !== 'jugar'; $('lista').scrollLeft = 0; scrollTo(0, 0); if (vista === 'jugar') abrePartida(); else abre(ultima[vista]);
  }
  // ---------- Apariencia ----------
  const gusto = { tablero: 'nogal', fichas: 't-', ...lee('estilo', {}) };
  function viste() {
    document.documentElement.dataset.tablero = gusto.tablero; juegoF = gusto.fichas;
    $('tableros').innerHTML = [['nogal', 'Nogal'], ['marmol', 'Mármol'], ['coral', 'Coral']].map(([k, n]) => `<button type="button" data-v="${k}" data-tablero="${k}" aria-pressed="${k === gusto.tablero}"><i></i>${n}</button>`).join('');
    $('fichas').innerHTML = [['t-', 'Talladas'], ['', 'Clásicas']].map(([k, n]) => `<button type="button" data-v="${k}" aria-pressed="${k === gusto.fichas}"><span>${icono(6, k)}${icono(-2, k)}</span>${n}</button>`).join('');
  }
  $('estilo').addEventListener('click', e => { const b = e.target.closest('[data-v]'); if (!b) return; gusto[b.parentNode.id === 'fichas' ? 'fichas' : 'tablero'] = b.dataset.v; guarda('estilo', gusto); viste(); lista(); pinta(); $('comidas').querySelectorAll('use').forEach(u => u.setAttribute('href', '#' + juegoF + u.getAttribute('href').slice(-2))); });
  viste();
  addEventListener('hashchange', ruta); avance(); ruta();
}
