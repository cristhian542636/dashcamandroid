# Dashcam Local

App Android de dashcam con IA, **local-first**: todo el video y los datos se quedan en el celular.
Probada contra Samsung Galaxy S25 Ultra (Android 15, One UI 7).

> Estado: **Fase 1 en desarrollo** (dashcam base). La Fase 2 (IA en el dispositivo) viene después.

## Estructura

```
core/   Lógica pura en Kotlin/JVM (impacto, bucle de almacenamiento, térmico). Pruebas unitarias.
app/    App Android: servicio en primer plano, CameraX, Room, Compose.
```

## Compilar

Requisitos: JDK 17 o superior y Android SDK con la plataforma 37.2 (Android Studio la instala sola).

```bash
./gradlew :core:test
```

```bash
./gradlew :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar por USB

1. En el celular: **Ajustes → Acerca del teléfono → Información de software**, toca 7 veces
   "Número de compilación" para activar las opciones de desarrollador.
2. **Ajustes → Opciones de desarrollador → Depuración por USB**: activar.
3. Conecta el cable y acepta la huella RSA en el celular.

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

(Las secciones de configuración de Samsung, Rutinas y prueba en el auto se completan al cerrar la Fase 1.)
