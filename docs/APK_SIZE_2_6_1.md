# CINEMA ZERO 2.6.1 — APK pequeña sin recortar funciones

## Cambio de empaquetado

El instalador automático anterior es una **APK Debug universal**. Incluye los
archivos nativos de WebRTC para varias arquitecturas, lo que puede aumentar
notablemente su tamaño. En v2.6.1 el CI genera y publica tres APK firmadas
para pruebas a partir del **mismo código fuente**:

- **CINEMA-ZERO-v2.6.1-arm64.apk** — solo bibliotecas ARM64. Recomendada para
  la mayoría de móviles actuales con CPU de 64 bits.
- **CINEMA-ZERO-v2.6.1-arm32.apk** — bibliotecas ARM de 32 bits para
  dispositivos compatibles.
- **CINEMA-ZERO-v2.6.1.apk** — universal; se mantiene como alternativa
  para dispositivos no cubiertos por las anteriores, incluidas arquitecturas x86.

Android elige la variante adecuada por su arquitectura. Un dispositivo con
CPU ARM64 puede ejecutar Android de 32 bits, por lo que **hay que comprobar
la ABI que admite el sistema operativo**, no solo la CPU. Si aparece «app no
instalada», prueba la universal y comprueba la firma previa/espacio libre.

## Release optimizada

La compilación `:app:assembleRelease` es **independiente** de la Debug. Ahora
usa R8 `minifyEnabled true`, `shrinkResources true`, configuración optimizada
de ProGuard y reglas de conservación para los bindings JNI de WebRTC y el
proveedor de opciones Cast. La salida predeterminada sigue siendo una **APK
Release universal sin firmar**, no instalable hasta que el propietario la firme.
El workflow manual `sign-release.yml` usa los secretos del propietario
(si están configurados) para obtener una Release firmada y verificable.

No se redistribuye una Release sin firmar como si fuese instalable, ni se
sube a GitHub un certificado privado.

## Comprobación automática

En cada CI se verifican:
1. Los contratos Java y Node existentes para LIVE Share, Cast, Android TV,
   tablet, salas y controles.
2. La generación de ambas arquitecturas ARM y la APK universal.
3. La firma de pruebas y el `versionCode`/`versionName` de cada instalador.
4. Que ARM64 contiene bibliotecas únicamente para ARM64, y ARM32 para ARM32.
5. Que ambas APK de arquitectura sean menores que la universal; los
   tamaños exactos se imprimen como `APK_BYTES` en los logs de CI.
6. Que Release compile con optimización R8 y siga siendo no depurable.

## Limitaciones y pruebas manuales

- La reducción por ABI elimina **duplicados para arquitecturas no usadas**,
  no funciones. WebRTC, Media3, HLS/DASH, Cast, TV y LIVE Share permanecen.
- El efecto real sobre el tamaño depende de las bibliotecas empaquetadas;
  la CI informa cifras medidas y no se promete un número fijo.
- Las APK automáticas siguen siendo **Debug**. La firma Debug puede
  cambiar de una ejecución a otra y exigir desinstalar una versión anterior.
- R8 se verifica por compilación, pero aún falta probar una **Release
  firmada real** con Cast, WebRTC, WebView y servicios foreground en dispositivos.
- No se ha hecho una prueba física con todos los chipsets ni Chromecast.
