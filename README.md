# Molina Legacy

## Ajedrez (`ajedrez/`)

Juego y curso de ajedrez en español. Abre `ajedrez/index.html` en el navegador; no necesita instalación ni internet.

- **Piezas:** cómo se mueve cada ficha, su estrategia y retos; enroque, al paso, coronación y mate.
- **Aperturas:** líneas explicadas jugada por jugada, para verlas y practicarlas, con qué responder si el rival juega otra cosa.
- **Táctica:** mates, trucos para ganar material y finales.
- **Apariencia:** tablero de nogal, mármol o coral, y fichas talladas o clásicas.
- **Jugar:** partida contra la máquina en cuatro niveles, con el porqué de cada jugada, las opciones del jugador, pistas, deshacer y repaso de la partida.

Archivos: `motor.js` (reglas y búsqueda), `explica.js` (el porqué de las jugadas), `lecciones.js` (contenido del curso), `juego.js` (pantalla).

Fichas talladas y texturas: dibujo propio. Fichas clásicas de Colin M.L. Burnett, Wikimedia Commons (licencia BSD/GFDL/GPL).

### App para Android (`ajedrez/android/`)

`construir.sh` arma el APK (Android 7 o superior, sin permisos ni internet). La firma no está en el repositorio: sin la misma firma, el teléfono no acepta una actualización sobre la app instalada.

## Mundo al Día (`mundo/`)

Aplicación para aprender y vivir mejor informado. Abre `mundo/index.html` en el navegador.

- **Mundo:** ocho islas (dinero, IA, salud, mente, derechos, negocio, seguridad digital y criterio) con cuatro lecciones cada una.
- **Radar:** cifras de Colombia con fecha y fuente. Dentro de claude.ai también permite consultar novedades con Claude.
- **Rutina:** seis hábitos diarios, racha y calendario.
- **Cuentas:** deuda, ahorro contra inflación, colchón, horas de trabajo y señales de estafa.

Archivos: `contenido.js` (lecciones y cifras), `islas.js` (dibujos), `app.js` (pantallas y cálculos). Para actualizar el radar, cambia `RADAR` y `RADAR_FECHA` en `contenido.js` después de confirmar cada cifra.
