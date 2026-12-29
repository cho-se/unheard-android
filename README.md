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
    <a href="https://github.com/cho-se/unheard-android/releases">Releases APK</a>
    &nbsp;·&nbsp;
    <a href="https://cho-se.github.io/unheard-lyrics/">Unheard Lyrics</a>
  </p>
</div>

---

## Arquitectura (Fase 1)

Aplicación nativa ultraligera para Android (`com.chose.unheard`, **Android 8.0+ / API 26–35**) diseñada para funcionar con fluidez incluso en teléfonos modestos, combinando un núcleo compilado en **Rust** con una interfaz reactiva en **Kotlin / Jetpack Compose**.

### 1. Núcleo en Rust (`rust/unheard-core` + UniFFI)
- **`auth.rs`** — Cliente HTTP (`reqwest` + `rustls-tls`, cero OpenSSL) conectado a `unheard-api` para verificar llaves `UNH-XXXX-XXXX` y crear cuentas rápidas sin correo ni contraseña.
- **`ai.rs`** — Validación de llaves de **Google Gemini** y **OpenRouter** (incluyendo intercambio OAuth PKCE `S256`) y motor de traducción de letras al vuelo preservando marcas de tiempo LRC.
- **`lrc.rs`** — Parser de alto rendimiento para letras estándar `[mm:ss.xx]` y **Enhanced LRC word-by-word** (`<mm:ss.xx>` y etiquetas inline), con soporte completo UTF-8 / cirílico.
- **`innertube.rs`** — Modelos tipados (`Track`, `SearchResult`, `StreamInfo`) preparados para el streaming de YouTube Music en la Fase 2.

### 2. Interfaz Nativa (`app/` — Jetpack Compose)
- **3 temas visuales en tiempo real:**
  - **Expresivo** — Material 3 Expressive monocromático oscuro, esquinas suaves, píldoras y físicas de resorte.
  - **Simple** — Minimalista negro puro `#000000` y blanco `#FFFFFF` pensado para pantallas OLED y máximo ahorro.
  - **Brutalista** — Neo-brutalista monocromático con bordes rectos marcados, sombras duras desplazadas y tipografía industrial + monoespaciada.
- **5 idiomas instantáneos sin reiniciar:** Español (`ES`), English (`EN`), Português (`PT`), Bahasa Indonesia (`ID`) y Русский (`RU`) con tipografías empaquetadas (`Albert Sans`, `Noto Sans`, `Oswald`, `JetBrains Mono`) y cobertura completa latina + cirílica.
- **Shader ambiental acelerado por GPU:** AGSL `RuntimeShader` nativo en Android 13+ (API 33+) y fallback ligero en `Canvas` para Android 8.0–12L (API 26–32).
- **Bóveda local cifrada:** Tokens `UNH-XXXX-XXXX`, cookies de sesión de YouTube Music y API keys de IA cifradas localmente mediante `AndroidKeyStore` (`AES-256-GCM`). Nunca abandonan el teléfono.

---

## Compilación Local

### Requisitos
- **JDK 17** + **Android SDK 35** + **Android NDK 27**
- **Rust** (`stable`) con targets `aarch64-linux-android` y `armv7-linux-androideabi`
- [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk)

### Pasos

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

# 4. Compilar APK Debug y Release
cd ../..
./gradlew assembleDebug assembleRelease
```

---

## Compilación en la Nube y Dual-Release

Cada `push` a `main` ejecuta [`.github/workflows/build-apk.yml`](./.github/workflows/build-apk.yml), corre `cargo test`, compila las librerías `.so` con NDK, genera los bindings UniFFI y publica `Unheard-release.apk` y `Unheard-debug.apk` como artefactos descargables.

Al publicar un tag `v*` (por ejemplo `v0.1.0`):
1. Crea automáticamente el **GitHub Release** con el APK en `cho-se/unheard-android`.
2. Si está configurado el secret `UNHEARD_RELEASE_TOKEN` (PAT con permiso `Contents: Read and write` sobre `cho-se/unheard`), replica el Release y el APK en [`cho-se/unheard`](https://github.com/cho-se/unheard/releases/latest) para mantener siempre actualizado el botón de descarga de [cho-se.github.io/unheard](https://cho-se.github.io/unheard/).
