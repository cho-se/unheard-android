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
- **`innertube.rs`** — Cliente completo de YouTube Music (`FEmusic_home`, búsqueda con filtros y sugerencias en vivo, detalle de álbumes/artistas/playlists, cola *Up Next*, biblioteca personal autenticada localmente con `SAPISIDHASH` y resolución directa de audio `Opus`/`AAC` sin anuncios).
- **`lyrics.rs` + `lrc.rs`** — Integración con **Unheard Lyrics** (`GET /api/lyrics/{track_id}`, búsqueda de respaldo y votos `▲`), parseando en Rust tanto LRC estándar `[mm:ss.xx]` como **Enhanced LRC word-by-word** (`<mm:ss.xx>` y etiquetas inline).
- **`auth.rs`** — Cliente HTTP (`reqwest` + `rustls-tls`, cero OpenSSL) para cuentas `UNH-XXXX-XXXX` sin correo ni contraseña.

### 2. Motor Multimedia e Interfaz Nativa (`app/` — Compose + Media3)
- **`UnheardPlaybackService`** — Reproducción en segundo plano con `MediaSessionService` + `ExoPlayer`, resolución *just-in-time* y renovación automática de enlaces caducados, controles en pantalla de bloqueo / notificación / Bluetooth, Audio Focus y buffers moderados para bajo consumo de RAM.
- **3 temas visuales a 60fps (`graphicsLayer`):**
  - **Expresivo** — Material 3 Expressive monocromático oscuro con físicas de resorte reales.
  - **Simple** — Negro puro `#000000` y blanco `#FFFFFF` con transiciones editoriales rápidas.
  - **Brutalista** — Neo-brutalista con bordes rectos, colapso mecánico de sombras duras y tipografía `Oswald` + `JetBrains Mono`.
- **Reproductor completo + Letras word-by-word:** Shader ambiental GPU (AGSL en Android 13+ / Canvas en API 26–32) alimentado con los colores dominantes de la portada (con pausa automática en segundo plano) y barrido de letras palabra por palabra a 60fps.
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
