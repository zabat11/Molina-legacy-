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

## Molina Music (`musica/`)

Reproductor para Android (10 o superior) de la música que ya está en el teléfono. No tiene permiso de internet.

- **Reproductor:** canciones, álbumes, artistas, carpetas, géneros, búsqueda, favoritas, listas y cola; sigue sonando con la pantalla apagada.
- **Memoria:** anota qué se escucha de verdad, qué se salta y qué sonó antes.
- **Recomendaciones:** «Para usted ahora», «Mi mezcla» (no se acaba), «Hace rato no la oye» y un aleatorio que deja para después lo recién oído. Todo se calcula en el teléfono.
- **Copia de seguridad:** historial, favoritas, listas y vetadas en un archivo JSON.
- **Audios de ElevenLabs:** van aparte y no cuentan en la memoria.

Archivos en `app/src/main/java/co/molinalegacy/musica/`: `Servicio.kt` (sonido), `Contador.kt` y `Memoria.kt` (lo que aprende), `Recomendador.kt` (lo que sugiere), `Copia.kt` (copia de seguridad), `Biblioteca.kt` (lee el teléfono), `Pantallas.kt` y `Reproductor.kt` (pantalla).

Con JDK 21 y el SDK de Android 36, desde `musica/`: `gradle :app:testDebugUnitTest` prueba y `FIRMA=/ruta/molina-music.jks CLAVE=... gradle :app:assembleRelease` arma el APK. Para una versión nueva, sube `versionCode` y usa la misma firma.

Fuentes Figtree y Gabarito, licencia OFL (incluida).
