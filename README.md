<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./assets/brand/icon-white.svg">
    <source media="(prefers-color-scheme: light)" srcset="./assets/brand/icon-black.svg">
    <img alt="Unheard" src="./assets/brand/icon-white.svg" width="110">
  </picture>
</p>

<div align="center">
  <h1>Unheard for Android</h1>
  <p><strong><em>Simple, for Everyone.</em></strong></p>

  <p>
    <a href="https://cho-se.github.io/unheard/"><strong>Sitio oficial ↗</strong></a>
    &nbsp;·&nbsp;
    <a href="https://github.com/cho-se/unheard-android/actions/workflows/build-apk.yml">Builds (GitHub Actions)</a>
    &nbsp;·&nbsp;
    <a href="https://github.com/cho-se/unheard/releases/latest">Descargar APK</a>
    &nbsp;·&nbsp;
    <a href="https://cho-se.github.io/unheard-lyrics/">Unheard Lyrics</a>
  </p>
</div>

---

## Arquitectura

Cliente nativo ultraligero de YouTube Music sin anuncios para Android (`com.chose.unheard`, **Android 8.0+ / API 26–35**), diseñado para correr a **60fps reales incluso en teléfonos de entrada** (como Unisoc T606 / Moto G04s) combinando un núcleo en **Rust** con **Jetpack Compose** y **Media3**.

### 1. Núcleo en Rust (`rust/unheard-core` + UniFFI)
- **`innertube.rs`** — Cliente completo de YouTube Music (`FEmusic_home`, búsqueda con filtros y sugerencias en vivo, álbumes, perfiles de artista, creación y sincronización de playlists, cola *Up Next*, biblioteca personal autenticada localmente con `SAPISIDHASH` y resolución directa de audio `Opus`/`AAC` sin anuncios).
- **`lyrics.rs` + `lrc.rs`** — Integración con **Unheard Lyrics** (`GET /api/lyrics/{track_id}` y votos `▲`; si la letra se subió con otro video de la misma canción, la encuentra por título y artista, con o sin acentos), parseando en Rust tanto LRC estándar `[mm:ss.xx]` como **Enhanced LRC word-by-word** (`<mm:ss.xx>` y etiquetas inline).
- **`auth.rs`** — Cliente HTTP (`reqwest` + `rustls-tls`, cero OpenSSL) para cuentas `UNH-XXXX-XXXX` sin correo ni contraseña.

### 2. Motor Multimedia e Interfaz Nativa (`app/` — Compose + Media3)
- **`UnheardPlaybackService`** — Reproducción en segundo plano con `MediaSessionService` + `ExoPlayer`, resolución *just-in-time* y renovación automática de enlaces caducados, controles en pantalla de bloqueo / notificación / Bluetooth, Audio Focus y buffers moderados para bajo consumo de RAM.
- **3 temas visuales, cada uno con su propio reproductor y su propio perfil de artista**, animados solo en fases de dibujo y layout (`graphicsLayer`):
  - **Expresivo** — Estilo Material 3 Expressive: formas que se transforman, resortes reales y color de acento tomado de la portada que suena.
  - **Simple** — Negro puro `#000000` y blanco `#FFFFFF`, líneas finas y transiciones editoriales rápidas.
  - **Liquid Glass** — Barras flotantes que desenfocan y refractan lo que tienen detrás (AGSL en Android 13+, solo desenfoque en Android 12, casi opacas en versiones anteriores). ⚠️ Consume bastante más GPU y batería que los otros dos temas; tiene una calidad ligera en Ajustes.
- **Temas** — Crea uno con IA, impórtalo desde un archivo o pegando su texto, o toma uno de la comunidad. Un tema es un JSON corto de colores y forma; la app corrige los colores que no se leen. Hay un botón que copia el prompt con el formato para usar cualquier IA externa. Lo que alguien envía a la comunidad no aparece hasta que se aprueba.
- **IA opcional** — Desactivada hasta que la conectas con una llave de Google AI Studio o con tu cuenta de OpenRouter. Traduce las letras a cualquier idioma y crea temas a partir de una frase. La llave se guarda cifrada en el teléfono y solo se envía al proveedor que elegiste.
- **Inicio sin fin** — Sigue las páginas de tu inicio de YouTube Music y después agrega novedades, listas y radios de lo que escuchas.
- **Playlists propias** — Se guardan en el teléfono o se conectan con tu cuenta de YouTube Music (como listas privadas, con cambios en los dos sentidos). Lo que hagas sin conexión se sincroniza después.
- **Perfil de artista** — Foto, oyentes, canciones populares, discografía, artistas parecidos y biografía. Mantén pulsada cualquier canción para abrir su menú: lista, artista, álbum, radio, a continuación.
- **Ajustes en la esquina superior** — Acento, tipografía, esquinas, distribución del inicio, portada, barra de progreso, gestos, temporizador para dormir, letras, nivel de animación, máxima fluidez para pantallas de 90, 120 Hz o más, IA y temas.
- **Reproductor completo + Letras word-by-word:** Shader ambiental GPU (AGSL en Android 13+ / Canvas en API 26–32) alimentado con los colores dominantes de la portada (con pausa automática en segundo plano). Las letras se pintan palabra por palabra en un solo nodo de texto por línea, suben en ola y se pueden personalizar por completo (modo, tamaño, color, sincronía, efectos).
- **5 idiomas en vivo (`ES`, `EN`, `PT`, `ID`, `RU`)** y bóveda local cifrada con `AndroidKeyStore` (`AES-256-GCM`).

---

## Compilación Local

```bash
# 1. Ejecutar pruebas unitarias del núcleo en Rust
cd rust/unheard-core
cargo test

# 2. Compilar librerías nativas (.so) para Android
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -o ../../app/src/main/jniLibs \
  build --release

# 3. Generar bindings Kotlin con UniFFI
cargo build --lib
cargo run --bin uniffi-bindgen -- generate \
  --library target/debug/libunheard_core.so \
  --config uniffi.toml \
  --no-format \
  --language kotlin \
  --out-dir ../../app/src/main/java

# 4. Compilar APK Release (R8 + shrinkResources)
cd ../..
./gradlew assembleRelease
```
