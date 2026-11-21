# Matriz de pruebas reales — CINEMA ZERO 0.2.0

## Preparación
Anfitrión: Android 8+ con APK de CI. Invitado: otro Android o iPhone con navegador moderno. Desactiva datos móviles **solo en el invitado**, manteniendo Wi-Fi y conexión local. Usa primero el vídeo de demostración incluido. No dependas de Youtube o DRM.

## Pruebas mínimas en dos dispositivos
1. El anfitrión activa hotspot; el invitado se une y acepta permanecer en Wi-Fi sin Internet.
2. En la APK, pulsa **Probar vídeo de demostración** y **Iniciar sala**.
3. Verifica EMITIENDO + QR; comprueba que la IP coincide con la del hotspot.
4. El invitado escanea QR, carga el vídeo y pulsa **Unirme a la sala**.
5. El anfitrión pulsa Reproducir para todos. Comprueba vídeo **y audio** en ambos.
6. Un invitado que entra 20 segundos después debe sincronizarse sin devolver el vídeo a 0.
7. Pausa, saltos ±10 segundos, scrub y botón de sincronizar; documenta desfase.
8. Comprueba pantalla completa y reconexión al perder/restaurar Wi-Fi local.
9. Usa **Compartir invitación** y **Copiar enlace privado**.
10. Detén desde la notificación Android. El invitado ya no debe poder acceder al servidor.
11. Repite con MP4 de mayor tamaño y con URL HTTPS directa; verifica HTTP Range.
12. Repite tras apagar pantalla del anfitrión y con ahorro de batería; anota restricciones del fabricante.

## Criterios de publicación
- Sin cierres ni ANR.
- CI verde y artifact APK disponible.
- Permisos explícitos del servicio Android en el móvil objetivo.
- Audio reproducible en Chrome y navegador alternativo.
- Alineación entre participantes medida con vídeos de referencia.
- Sin datos móviles ni Internet en invitados (sí acceso a red local).
- Sin acceso al contenido desde terceros sin el enlace privado.

Registra resultados como PASS/FAIL/NO_PROBADO. **No marques PASS sin reproducir el caso en un dispositivo real.**
