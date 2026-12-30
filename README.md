# AI Learns to Drive — Android

Un pequeño port Android jugable: una población de coches explora una pista circular, usa sensores para detectar los bordes y mejora generación tras generación mediante mutación genética.

## Crear el APK

En Android Studio, abre este proyecto y ejecuta `assembleDebug`, o usa la acción **Android APK** de GitHub. El APK de depuración se publica como artefacto descargable en cada ejecución.

Requisitos locales: JDK 17 y Android SDK Platform 35.

```sh
gradle assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`. La app funciona en orientación horizontal y no necesita permisos ni conexión a internet.
