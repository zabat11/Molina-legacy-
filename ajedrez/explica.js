// Explicador: dice en palabras qué logra una jugada y qué arriesga, mirando la posición real.
const Explica = (() => {
  const M = Motor, V = [0, 1, 3, 3, 5, 9, 100], abs = Math.abs;
  const NOM = ['', 'peón', 'caballo', 'alfil', 'torre', 'dama', 'rey'], fem = q => abs(q) === 4 || abs(q) === 5;
  const art = q => (fem(q) ? 'la ' : 'el ') + NOM[abs(q)];
  const es = s => s.replace(/[KQRBN]/g, x => ({ K: 'R', Q: 'D', R: 'T', B: 'A', N: 'C' })[x]);
  const tras = (p, m) => { const q = M.copia(p); M.mover(q, m); return q; };
  const pasa = p => { const q = M.copia(p); q.t = -q.t; q.e = -1; return q; };
  const pts = n => `${n} punto${n === 1 ? '' : 's'}`;

  // Cuánto gana quien mueve si empieza a capturar en la casilla `s`, contando las recapturas.
  function cambio(p, s, l = M.legales(p)) {
    const c = l.filter(m => m.t === s && m.x && !m.ep).sort((a, b) => V[abs(a.p)] - V[abs(b.p)]); if (!c.length) return { v: 0 };
    return { v: Math.max(0, V[abs(c[0].x)] - cambio(tras(p, c[0]), s).v), m: c[0] };
  }
  // Piezas que quien mueve puede ganar ya mismo: Map casilla -> {v, m}
  function presas(p) { const l = M.legales(p), r = new Map(); for (const m of l) if (m.x && !m.ep && !r.has(m.t)) { const c = cambio(p, m.t, l); if (c.v > 0) r.set(m.t, c); } return r; }
  const mateEn1 = p => M.legales(p).find(m => { const q = tras(p, m); return M.jaque(q) && !M.legales(q).length; });
  const alcance = (p, s) => { const q = p.b[s] * p.t > 0 ? p : pasa(p); return M.legales(q).filter(m => m.f === s).length; };
  const peonesEn = (b, col, c) => { let n = 0; for (let f = 1; f < 7; f++) if (b[f * 16 + col] === c) n++; return n; };
  function pasado(b, s, t) { for (let f = (s >> 4) + t; f > 0 && f < 7; f += t) for (const d of [-1, 0, 1]) { const x = (s & 7) + d; if (x >= 0 && x < 8 && b[f * 16 + x] === -t) return false; } return true; }

  // Devuelve {si: [lo que logra], no: [lo que arriesga]}. `yo` es el color de la persona; `prev`, la jugada anterior.
  function jugada(p, m, yo, prev, rapido) {
    const t = p.t, q = abs(m.p), b = p.b, d = tras(p, m), si = [], no = [], de = M.nombre(m.f), a = M.nombre(m.t);
    const quien = (x, s) => x * yo > 0 ? `tu ${NOM[abs(x)]} de ${M.nombre(s)}` : `${art(x)} ${x > 0 ? 'blanc' : 'negr'}${fem(x) ? 'a' : 'o'} de ${M.nombre(s)}`;
    const lo = x => fem(x) ? 'la' : 'lo', atras = q > 1 && ((m.t >> 4) - (m.f >> 4)) * t < 0;
    const enJ = M.jaque(p), daJ = M.jaque(d), resp = M.legales(d), legal = M.legales(p);
    if (daJ && !resp.length) return { si: ['Es jaque mate: el rey está atacado y no puede moverse, tapar ni capturar.'], no };
    if (!resp.length) return { si, no: ['Ahoga al rey: no está en jaque, pero no tiene jugadas. La partida termina en tablas.'] };
    if (legal.length === 1) si.push('Es la única jugada legal que hay.');
    if (enJ) si.push(q === 6 ? 'Saca el rey del jaque.' : m.x ? 'Responde al jaque capturando.' : 'Tapa el jaque con otra pieza.');

    const antes = presas(pasa(p)), ahora = presas(d), riesgo = ahora.get(m.t)?.v || 0;
    if (daJ) { const rey = d.b.indexOf(-6 * t), z = M.copia(d); z.b[m.t] = 0; const otra = M.jaque(z), s = M.copia(d); s.t = t; const mia = M.legales(s).some(x => x.f === m.t && x.t === rey);
      si.push(otra && mia ? 'Da jaque doble: solo sirve mover el rey.' : otra ? 'Da jaque descubierto: al quitarse, destapa a otra pieza que ataca al rey.' : 'Da jaque: el rival tiene que atenderlo antes que cualquier otra cosa.'); }
    if (m.x) {
      const vx = V[abs(m.x)], neto = vx - (m.ep ? 0 : riesgo), xs = m.ep ? m.t - 16 * t : m.t, x = quien(m.x, xs), rec = prev?.x && prev.t === m.t;
      if (rec) si.push(`Recaptura en ${a}: recupera lo que acababan de quitarle.`);
      else if (neto > 0) si.push(riesgo ? `Captura ${x}. Aunque recapturen, gana ${pts(neto)}.` : `Captura ${x} y nadie puede cobrársela: gana ${pts(vx)}.`);
      else if (!neto) si.push(`Cambia ${art(m.p)} por ${x}: valen lo mismo, así que queda parejo.`);
      else no.push(`Captura ${x}, pero entrega más de lo que gana.`);
      if (m.ep) si.push('Es una captura al paso.');
    }
    if (m.pr) si.push(`Corona: el peón se convierte en ${NOM[m.pr]}.`);
    if (m.en) si.push('Enroca: guarda el rey detrás de los peones y pone la torre en juego.');
    if (!m.x && !enJ && q < 6 && antes.has(m.f) && !riesgo) { const o = antes.get(m.f).m; si.push(`${atras ? 'Se devuelve' : 'Se quita de ahí'} porque ${quien(o.p, o.f)} ${lo(m.p)} podía capturar en ${de}. En ${a} queda a salvo.`); }
    for (const [s, c] of antes) if (s !== m.f && d.b[s] === b[s] && !ahora.has(s)) si.push(`Protege ${quien(b[s], s)}, que ${quien(c.m.p, c.m.f)} amenazaba.`);
    if (!enJ && !rapido) { const mt = mateEn1(pasa(p)); if (mt && !mateEn1(d)) si.push(`Evita un mate: el rival amenazaba ${es(M.san(pasa(p), mt))}.`); }

    // Amenazas nuevas: qué podría ganar si le tocara mover otra vez.
    const s2 = pasa(d), viejas = presas(p), nuevas = [...presas(s2)].filter(([s]) => abs(d.b[s]) < 6 && !(viejas.has(s) && b[s] === d.b[s])).sort((x, y) => V[abs(d.b[y[0]])] - V[abs(d.b[x[0]])]);
    const pega = !riesgo ? nuevas.filter(([, c]) => c.m.f === m.t) : [], nn = pega.map(([s]) => quien(d.b[s], s));
    if (daJ && pega.length) si.push(`Ataque doble: además del jaque, amenaza ${nn[0]}.`);
    else if (pega.length > 1) si.push(`Ataque doble: amenaza ${nn[0]} y ${nn[1]} al mismo tiempo.`);
    else if (nuevas.length && (!riesgo || nuevas[0][1].m.f !== m.t)) { const [s, c] = nuevas[0]; si.push(c.m.f === m.t && q === 1 && abs(d.b[s]) > 1 ? `Ataca con un peón ${quien(d.b[s], s)} para obligar${fem(d.b[s]) ? 'la' : 'lo'} a moverse.` : c.m.f === m.t ? `Amenaza capturar ${quien(d.b[s], s)}.` : `Abre paso: ahora ${quien(c.m.p, c.m.f)} amenaza ${quien(d.b[s], s)}.`); }
    if (!daJ && !rapido) { const mt = mateEn1(s2); if (mt && !mateEn1(p)) si.push(`Amenaza mate con ${es(M.san(s2, mt))}.`); }
    if (!riesgo && q > 2 && q < 6) for (const r of [...(q !== 3 ? [1, -1, 16, -16] : []), ...(q !== 4 ? [15, 17, -15, -17] : [])]) {
      let s = m.t + r, uno = -1; for (; !(s & 0x88); s += r) { const x = d.b[s]; if (!x) continue; if (x * t > 0) break; if (uno < 0) { if (abs(x) === 1 || abs(x) === 6) break; uno = s; } else { if (abs(x) === 6 || V[abs(x)] > V[abs(d.b[uno])] && V[abs(x)] > V[q]) si.push(`Clava ${quien(d.b[uno], uno)}: si se quita, queda expuesta la pieza de atrás (${NOM[abs(x)]}).`); break; } }
    }

    // Ideas de posición
    const fila = t > 0 ? m.t >> 4 : 7 - (m.t >> 4), fila0 = t > 0 ? m.f >> 4 : 7 - (m.f >> 4), col = m.t & 7, piezas = b.filter(x => abs(x) > 1 && abs(x) < 6).length, inicio = piezas >= 11, final = piezas <= 5;
    if (q === 1 && !m.x) {
      if ((col === 3 || col === 4) && (fila === 3 || fila === 4)) si.push('Ocupa el centro: desde ahí se controla más tablero.');
      else if (col === 2 && fila === 3 && inicio) si.push('Presiona el centro desde el lado.');
      const abre = []; if (inicio && fila0 === 1) { const base = t > 0 ? 0 : 112; for (const [c, f] of [[4, 5], [3, 2], [6, 5], [1, 2]]) if (col === c && b[base + f] === 3 * t) abre.push('al alfil'); if (col === 4 && b[base + 3] === 5 * t) abre.push('a la dama'); }
      if (abre.length) si.push(`Le abre camino ${abre.join(' y ')}.`);
      for (const dx of [-1, 1]) { const s = m.t + 16 * t + dx; if (!(s & 0x88) && d.b[s] === t) { si.push(`Sostiene ${quien(d.b[s], s)}.`); break; } }
      if (pasado(d.b, m.t, t) && fila > 3) si.push(`Es un peón pasado: ningún peón rival lo frena y está a ${7 - fila === 1 ? 'un paso' : (7 - fila) + ' pasos'} de coronar.`);
      if ((col === 0 || col === 7) && fila === 2 && !final) si.push(`Quita la casilla ${M.nombre(m.t + 16 * t + (col ? -1 : 1))} a las piezas rivales${col === 7 ? ' y le da aire al rey' : ''}.`);
    } else if ((q === 2 || q === 3) && fila0 === 0) si.push(`Desarrollo: saca ${art(m.p)} para que empiece a trabajar${(m.f & 7) > 4 && p.c & (t > 0 ? 1 : 4) ? ' y acerca el enroque' : ''}.`);
    else if (q === 2 && fila >= 3 && fila < 6 && col > 1 && col < 6 && !riesgo) si.push('Centraliza el caballo: desde ahí alcanza más casillas.');
    if (q === 4 && !m.x) { const mios = peonesEn(d.b, col, t), suyos = peonesEn(d.b, col, -t); if (!mios && col !== (m.f & 7)) si.push(suyos ? 'Pone la torre en una columna semiabierta, para presionar el peón rival.' : 'Pone la torre en una columna abierta, por donde puede entrar.'); if (fila === 6) si.push('Llega a la séptima fila: ataca peones y encierra al rey.'); }
    if (q === 6 && !m.en && final && !enJ) { const c = s => Math.max(abs((s & 7) - 3.5), abs((s >> 4) - 3.5)); if (c(m.t) < c(m.f)) si.push('En el final el rey sale a pelear: se acerca al centro.'); }

    // Lo que arriesga
    const pierde = [...ahora].filter(([s]) => abs(d.b[s]) < 6 && !(m.x && s === m.t && V[abs(m.x)] >= riesgo)).sort((x, y) => y[1].v - x[1].v)[0];
    if (pierde) { const [s, c] = pierde; no.push(s === m.t ? `${art(m.p)[0].toUpperCase() + art(m.p).slice(1)} queda en peligro: ${quien(c.m.p, c.m.f)} puede capturar en ${a}.` : `${antes.has(s) ? 'Sigue sin resolver' : 'Descuida'} ${quien(d.b[s], s)}: ${quien(c.m.p, c.m.f)} puede capturar ahí.`); }
    if (!rapido && !daJ) { const mt = mateEn1(d); if (mt) no.unshift(`Permite mate con ${es(M.san(d, mt))}.`); }
    if (inicio && q === 5 && !m.x && fila0 === 0 && fila > 1) no.push('La dama sale temprano y la pueden perseguir.');
    if (q === 6 && !m.en && !enJ && p.c & (t > 0 ? 3 : 12)) no.push('Al mover el rey pierde el derecho a enrocar.');
    if (!si.length && !m.x) { const x = alcance(p, m.f), y = alcance(d, m.t); si.push(y > x && q > 1 ? `Mejora ${art(m.p)}: en ${de} tenía ${x} casilla${x === 1 ? '' : 's'} para ir y en ${a} tiene ${y}.` : atras ? `Se devuelve sin que nadie ${lo(m.p)} obligue: busca otra ruta o cuidar mejor su lado.` : 'Es una jugada tranquila: no amenaza nada inmediato.'); }
    return { si, no };
  }

  // Nota de una jugada según cuánto se aleja de la mejor (en centésimas de peón).
  function nota(mejor, v) {
    const c = mejor - v; if (mejor > 29000 && v < 29000) return v > 400 ? ['b', 'deja pasar el mate'] : ['c', 'deja pasar el mate']; if (v < -29000 && mejor > -29000) return ['c', 'error grave'];
    return c < 1 ? ['a', 'la mejor'] : c <= 45 ? ['a', 'muy buena'] : c <= 110 ? ['b', 'jugable'] : c <= 220 ? ['b', 'imprecisa'] : ['c', c > 450 ? 'error grave' : 'error'];
  }
  function balance(v) { return v > 29000 ? 'Tienes mate a la vista.' : v < -29000 ? 'Cuidado: la máquina tiene mate a la vista.' : v > 350 ? 'Vas ganando.' : v > 90 ? 'Vas un poco mejor.' : v > -90 ? 'La posición está pareja.' : v > -350 ? 'La máquina va un poco mejor.' : 'La máquina va ganando.'; }
  return { jugada, nota, balance, es, tras };
})();
