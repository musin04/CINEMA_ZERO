# CINEMA ZERO 0.3.0 — Streaming HLS local

## Objetivo
El anfitrión solicita una fuente HTTPS `.m3u8` y entrega las playlists y los fragmentos de vídeo a todos los invitados de la red Wi-Fi local. Los invitados NO necesitan acceso exterior ni instalar una APK. Su navegador recibe todo desde la IP del anfitrión.

## Requisitos y alcance
- Fuente HTTPS pública y accesible sin cookies ni credenciales.
- Playlists HLS conformes a RFC 8216, segmentos TS/fMP4, calidades anunciadas por la fuente.
- No se soportan `#EXT-X-KEY` cifradas, DRM, URLs de páginas con reproductor ni extracción de YouTube/TikTok.
- El anfitrión necesita datos móviles o Wi-Fi que pueda alcanzar la fuente.
- Se incluye hls.js 1.7.3 (Apache-2.0), empaquetado en el APK por GitHub Actions, no cargado desde CDN por los invitados.
- Vídeo passthrough: no mejora la resolución ni convierte codecs. Es posible que algún navegador no admita la pista.
- El reloj compartido funciona mejor para HLS VOD; las transmisiones en directo pueden diferir en buffer entre dispositivos.

## Cómo probar sin DRM
1. Utiliza el enlace HTTPS público: `https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8`.
2. En Android anfitrión, con Internet operativo, inicia CINEMA ZERO 0.3.0.
3. Pega la URL y toca INICIAR EMISIÓN.
4. En el invitado, desactiva datos móviles, conserva Wi-Fi, entra por QR y pulsa Entrar al cine.
5. Valida imagen, audio, selector de calidad y acciones Play/Pause/Seek en ambos dispositivos.
6. Repite con el origen MP4 y la demo local para comprobar que no existe regresión.

## Amenazas y límites
- Los invitados deben estar en una Wi-Fi confiable: transporte local HTTP SIN TLS.
- Se genera token aleatorio por sala; las URLs de segmentos incluyen HMAC del token.
- Se exige HTTPS y DNS de destino público; IPs privadas, locales y de loopback se rechazan.
- Ningún guest puede elegir arbitrariamente la URL del proxy: sólo URLs derivadas de los manifests de esa sala y firmadas.
- Las playlists y segmentos pueden consumir bastante ancho de banda/CPU y datos móviles. No hay caché ni rate-limit adaptativo avanzado.
- Las redirecciones HTTPS se validan. Sigue existiendo un riesgo residual de DNS rebinding entre resolución y conexión; NO abrir el puerto al exterior ni usar redes públicas.
- Requiere una verificación física en Android 15 + otros navegadores; compilar en verde no prueba la calidad de vídeo ni la compatibilidad universal.

## Compilación local
Android Studio necesita el archivo `app/src/main/assets/hls.min.js`. Puede generarse con:

```bash
mkdir -p .build-hls
npm install --prefix .build-hls --no-save --ignore-scripts --no-audit --no-fund hls.js@1.7.3
cp .build-hls/node_modules/hls.js/dist/hls.min.js app/src/main/assets/hls.min.js
```

GitHub Actions lo genera automáticamente durante cada build.
