# Dashcam Local

App Android de dashcam, **local-first**: todo el video, el GPS y los registros se quedan en el
celular. Pensada para un Samsung Galaxy S25 Ultra (Android 15, One UI 7) montado en el auto
mientras manejas, con el aire acondicionado encendido.

> Estado: **Fase 2 lista para probar en el auto** (IA en el dispositivo). La Fase 1 (dashcam
> base) está completa y probada.

## Qué hace (Fase 1)

- Graba de forma continua con la cámara principal trasera en **segmentos de 1 minuto**.
  1080p30 por defecto, 4K30 opcional, códec H.264 o H.265 y audio de la cabina (se puede apagar).
- **Grabación en bucle**: al pasar el límite (32 GB por defecto) borra los clips más antiguos
  que no estén protegidos. Los protegidos pueden ocupar hasta el 25% y nunca se borran solos.
- **Golpes y frenadas bruscas** (acelerómetro + GPS): protege el clip anterior, el actual y el
  siguiente, suena un aviso y registra el evento (hora, ubicación, velocidad, fuerza en g).
  También hay un botón **Proteger** en la pantalla y en la notificación.
- **Metadatos**: un punto GPS por segundo en la base de datos, un `.srt` (subtítulos) junto a
  cada clip y, opcionalmente, fecha, hora y velocidad dibujadas dentro del video.
- **Protección térmica**: baja la calidad solo ante avisos reales del sistema (estado térmico
  SEVERE o CRITICAL de Android), detiene en EMERGENCY y te avisa. Registra la temperatura cada
  30 s (exportable a CSV desde Ajustes).
- **Servicio en primer plano** con notificación fija (Proteger / Detener). Si Android lo mata,
  te avisa y la grabación se reanuda sola al volver a abrir la app.
- Galería con filtro de protegidos, reproductor, exportar a la Galería de Samsung y compartir.
- Pantalla encendida, **atenuada al mínimo** o apagada (la grabación sigue en todos los casos).

## Qué hace (Fase 2: IA en el celular)

- **Detección en tiempo real** de autos, buses, camiones, motos, bicicletas, peatones y
  semáforos con **YOLO11n**, corriendo en la **GPU** del celular con LiteRT (respaldo a CPU).
- **Aviso de colisión frontal**: si un vehículo o peatón dentro de tu carril se acerca tan rápido
  que el choque sería en menos de 2 s (ajustable), suenan cuatro pitidos por los **parlantes del
  auto** (Bluetooth) o del celular. La música baja un momento, no se corta.
- Para evitar falsos avisos: solo cuenta lo que está en el trapecio de tu carril, exige que se
  acerque a más de 5,4 km/h, que tú vayas a más de 15 km/h (ajustable), 3 cuadros seguidos y
  5 s entre avisos. El tiempo a colisión sale de cómo crece la caja en el último segundo.
- **La grabación nunca espera a la IA**: la IA corre en su propio hilo con cuadros pequeños
  (640×360) y descarta los que no alcanza a procesar. Máximo 12 cuadros/s; 5 con aviso térmico
  MODERATE y en pausa desde CRITICAL. Si la cámara no admite IA junto con la calidad de video
  elegida, se apaga la IA antes que bajar la calidad.
- Cada aviso queda en la base de datos (tipo, hora, lugar, velocidad, TTC, distancia) asociado
  al clip, que además queda **protegido** (solo ese clip, no los tres como en un golpe).
- **Modo depuración**: cajas con clase, distancia estimada y TTC sobre la vista previa, y el
  trapecio verde del carril para calibrarlo.
- **Pantalla de rendimiento** (Ajustes → Rendimiento de la IA): fps de la IA, tiempo por cuadro,
  GPU/CPU, estado térmico, temperatura de la batería (gráfico de 2 h), consumo en mA/W y en %/hora.

## Privacidad

- Los clips se guardan en la carpeta privada de la app
  (`Android/data/dev.localdashcam/files/Movies/clips`). No aparecen en la Galería ni se
  sincronizan con OneDrive / Samsung Cloud. **Se borran si desinstalas la app.**
- La app no tiene permiso de Internet y el respaldo en la nube está desactivado.
- El modelo de IA va dentro del APK y analiza los cuadros en memoria: no se guardan imágenes
  aparte ni se envía nada. Se quitó de LiteRT el módulo que descarga modelos desde Google Play.
- "Exportar a Galería" copia el clip a `Movies/DashcamLocal`. Desde ahí la Galería podría
  sincronizarlo si tienes la sincronización activada.

## Estructura

```
core/   Lógica pura en Kotlin/JVM, con pruebas unitarias:
        bucle de almacenamiento, detector de impacto, bloqueo de segmentos,
        política térmica, formato de metadatos/SRT, y en la Fase 2:
        preproceso de cuadros, decodificación YOLO, seguimiento, colisión
        frontal, sonido del aviso y consumo de batería.
app/    App Android:
        recording/  servicio, cámara (CameraX), segmentos, superposición, notificaciones
        ai/         modelo YOLO11n (LiteRT) y el analizador de cuadros
        alert/      sonido del aviso de colisión
        sensors/    GPS, acelerómetro, estado térmico
        storage/    carpeta de clips, limpieza en bucle, exportar/compartir
        data/       Room (clips, GPS, eventos, temperaturas) y ajustes (DataStore)
        ui/         pantallas en Compose: grabación, galería, reproductor, ajustes, permisos,
                    rendimiento
tools/  Exportación reproducible del modelo (export_model.sh, verify_model.py)
```

### Librerías y por qué

| Librería | Motivo |
|---|---|
| CameraX (core, camera2, lifecycle, video, view, effects) | API de cámara estable; graba MP4, permite elegir H.264/H.265 y dibuja la superposición dentro del video. |
| lifecycle-service | Que la cámara viva en el servicio y siga grabando con la pantalla apagada. |
| Room + KSP | Base de datos tipada para clips, puntos GPS, eventos y registro térmico. |
| DataStore Preferences | Ajustes clave-valor sin tablas. |
| Compose + Material3 + Navigation | Interfaz declarativa y navegación simple entre 5 pantallas. |
| Media3 ExoPlayer | Reproductor robusto, con los `.srt` como subtítulos. |
| Coroutines | Concurrencia simple para segmentos, limpieza y sensores. |
| `LocationManager` (del sistema) | GPS a 1 Hz sin depender de Google Play Services. |
| LiteRT 2.4 (+ litert-gpu) | Motor de IA de Google para Android: corre el modelo en la GPU (FP16) con respaldo a CPU, sin red. |
| YOLO11n (Ultralytics) | Detector pequeño (2,6 M parámetros) y preciso para COCO; exportado a 640×384 para el cuadro 16:9. |
| JUnit 5 | Pruebas de la lógica pura. |

## Compilar

Requisitos: JDK 17 o superior y el Android SDK con la plataforma **37.2** (Android Studio la
instala sola al abrir el proyecto). La app apunta a Android 15 (`targetSdk 35`, `minSdk 29`).

Pruebas unitarias:

```bash
./gradlew :core:test
```

APK de depuración:

```bash
./gradlew :app:assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

APK para probar en el auto (no depurable, más rápido para la IA; firmado con la misma clave de
depuración, así que se instala encima del anterior):

```bash
./gradlew :app:assembleRelease
```

Queda en `app/build/outputs/apk/release/app-release.apk`.

El modelo ya viene en `app/src/main/assets/`. Para regenerarlo (Python 3.11+):

```bash
tools/export_model.sh
```

Sin Android Studio, la plataforma se instala con:

```bash
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
```

## Instalar por USB

1. En el celular: **Ajustes → Acerca del teléfono → Información de software** y toca 7 veces
   **Número de compilación** para activar las Opciones de desarrollador.
2. **Ajustes → Opciones de desarrollador → Depuración por USB**: activar.
3. Conecta el cable USB-C y acepta la huella RSA en el celular.

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Primer uso

Al abrir la app aparece **Configuración inicial**:

1. **Cámara** (obligatoria), **Micrófono**, **Ubicación precisa** ("Mientras la app está en
   uso" + "Ubicación precisa") y **Notificaciones**.
2. **Sin restricción de batería**: acepta "Permitir" en el diálogo.
3. Sigue los pasos de Samsung de la sección siguiente.

Luego, en **Ajustes** revisa la resolución, el códec, el espacio máximo y el modo de pantalla.

## Configuración de Samsung (One UI 7)

Samsung cierra agresivamente las apps en segundo plano. Para que no corte la grabación:

1. **Batería sin restricciones**: Ajustes → Aplicaciones → Dashcam Local → Batería →
   **Sin restricciones**. (También desde la app: Ajustes → Permisos y batería → "Abrir
   información de la app").
2. **Que nunca se suspenda**: Ajustes → Batería → **Límites de uso en segundo plano**:
   - desactiva **Poner apps sin usar en suspensión**;
   - en **Apps que nunca se suspenden**, agrega **Dashcam Local**.
3. **Notificaciones**: deja activado el canal "Grabación" (es la notificación fija con
   Proteger/Detener).
4. Opcional: Ajustes → Mantenimiento del dispositivo → **Reinicio automático**. Si está
   activado, configura un horario en que no manejes.

## Rutina de Samsung: abrir la dashcam al subir al auto

Android 14+ no deja que un servicio de cámara arranque solo desde segundo plano. Por eso la
app tiene que **abrirse**: a mano o con una Rutina. Al abrirse, si está activado
**Ajustes → Empezar a grabar al abrir la app** (viene activado), empieza a grabar.

1. Ajustes → **Modos y Rutinas** → pestaña **Rutinas** → **+**.
2. **Si**: elige una de las dos opciones:
   - **Dispositivo Bluetooth** → conectado → elige el Bluetooth de tu auto; o
   - **Estado de carga** → **Cargando** (si usas el cargador solo en el auto).
3. **Entonces**: **Apps** → **Abrir una app** → **Dashcam Local**.
4. Guarda la rutina con un nombre como "Dashcam".

Notas:
- Si el celular está bloqueado, la app aparece sobre la pantalla de bloqueo y empieza a grabar
  igual.
- La rutina no detiene la grabación. Desconectar el Bluetooth o el cargador **no** la corta:
  sigue grabando aunque estés detenido en el tráfico. Se detiene con el botón Detener (en la
  app o en la notificación).

## Cómo probarla en el auto

Haz las pruebas de impacto y frenada **solo en un lugar seguro y vacío**. Nunca manipules el
celular mientras manejas.

### 1. Prueba en casa (5 minutos)
1. Abre la app y graba 3 minutos apuntando a la calle o a un reloj.
2. Detén y entra a **Galería**: deben aparecer 3 clips de ~1 minuto.
3. Abre uno: se debe ver la fecha/hora abajo a la izquierda. Con GPS, también la velocidad
   (y los subtítulos del `.srt`).
4. Prueba **Exportar a Galería** y **Compartir** con un clip.

### 2. Montaje
- Celular **en horizontal**, cámara despejada, lejos del sol directo y cerca de la salida
  del aire acondicionado. Cargador conectado.

### 3. Viaje normal (20–30 minutos)
- Verifica que la notificación "Dashcam grabando" esté siempre visible.
- Al volver, revisa en la galería que no falten minutos.
- **Mide el hueco entre clips**: reproduce el final de un clip y el inicio del siguiente y
  compara la hora dibujada en el video. Anota cuántos segundos se pierden (se espera entre
  0,3 y 1 s).
- Prueba los tres modos de pantalla (Ajustes → Pantalla e inicio).

### 4. Frenada brusca (lugar vacío)
- A unos 40 km/h, frena fuerte. Debe sonar un pitido y aparecer "Frenada brusca: clips
  protegidos". En la galería (filtro **Protegidos**) deben quedar protegidos el clip
  anterior, el actual y el siguiente.
- Si no salta, baja "Frenada brusca" en Ajustes (p. ej. 0,5 g). Si salta en curvas o
  baches, súbelo o aumenta el tiempo sostenido.

### 5. Golpe simulado (auto detenido)
- Con el auto estacionado, da un golpe seco con la palma al soporte. Para probar sin golpear
  fuerte, baja temporalmente "Golpe" a 1,5 g y vuelve luego al valor anterior (2,5 g).

### 6. Bucle de almacenamiento
- Pon el espacio máximo en **8 GB** y graba en 4K (~350–420 MB/min). A los ~20 minutos deben
  empezar a desaparecer los clips más antiguos **sin proteger**, y los protegidos deben
  quedar. Luego devuelve el límite a 32 GB.

### 7. Temperatura
- En un día caluroso, si Android emite un aviso térmico verás "Temperatura alta: grabando en …".
- Ajustes → **Exportar registro de temperaturas (CSV)** y envíamelo para ajustar la política.

### 8. Recuperación
- Mientras graba: Ajustes del celular → Aplicaciones → Dashcam Local → **Forzar detención**.
- Vuelve a abrir la app: debe mostrar "Grabación reanudada" y seguir grabando. El clip
  interrumpido aparece marcado como dañado.

### 9. Rutina
- Configura la Rutina, apaga el Bluetooth y enciéndelo de nuevo en el auto: la app debe
  abrirse y empezar a grabar (también con el celular bloqueado).

### Fase 2: IA y aviso de colisión

**10. En casa (5 minutos).**
- Ajustes → *Probar sonido del aviso*: con el celular conectado al auto por Bluetooth tiene que
  sonar por los parlantes del auto, también con música puesta (la música baja un momento).
- Activa *Modo depuración* y apunta la cámara a la calle o a una pantalla con video de tráfico:
  deben aparecer cajas (celeste = fuera de tu carril, amarillo = en tu carril, morado = semáforo).
  Arriba a la derecha debe decir **IA GPU 12 fps** (aprox.).
- Ajustes → *Rendimiento de la IA*: anota el tiempo por cuadro y si dice GPU o CPU.

**11. Calibrar el carril (auto detenido y montado).** Con el modo depuración, ajusta en Ajustes
*Centro del carril* y *Horizonte* hasta que el trapecio verde cubra tu carril y su borde
superior quede en el horizonte. Si mueves el soporte, recalibra.

**12. Viaje normal (30 minutos, modo depuración apagado).**
- Maneja como siempre. En tráfico normal **no debería sonar ningún aviso**: cada aviso falso
  cuenta. Anota la hora aproximada de cada uno.
- Con el modo depuración encendido (si alguien te acompaña para mirar): las distancias deben
  ser razonables (±30%) y el TTC solo debe aparecer en autos que se acercan.

**13. Aviso real, de forma segura.** Acercándote a un semáforo en rojo con autos detenidos a
más de 15 km/h, frena **un poco más tarde de lo normal** (sin riesgo): con el umbral de 2 s el
aviso debería sonar unos 2 s antes de llegar al auto detenido si no frenaras. Si suena
demasiado tarde o demasiado temprano, ajusta el umbral. **No provoques situaciones peligrosas.**

**14. Galería.** Los clips con aviso aparecen protegidos con motivo "Aviso de colisión" y, en el
reproductor, el evento con TTC, distancia y velocidad.

**15. Calor y batería.** Después de 30–60 minutos mira la pantalla de rendimiento: estado
térmico, temperatura y %/hora (con y sin cargador). Si la IA se pausa por calor, cuéntamelo.

### Registros técnicos (opcional)

Con el cable conectado:

```bash
adb logcat -s RecordingService SegmentLoop CameraPipeline LoopCleaner OverlayRenderer \
  ObjectDetector DetectionRunner AlertPlayer
```

### Qué contarme después de probar
- Segundos perdidos entre clips.
- Falsos positivos o golpes/frenadas no detectados (con los umbrales que usaste).
- El CSV de temperaturas y si viste avisos térmicos.
- Cualquier corte de la grabación (hora aproximada) y en qué modo de pantalla estabas.
- Fase 2: avisos falsos (hora y qué había adelante), avisos que no sonaron, si suena bien por
  el auto, los números de la pantalla de rendimiento y si vista previa o video se ven distintos.

## Limitaciones conocidas

- Entre segmentos se pierde una fracción de segundo (opción A: CameraX). Si molesta, se puede
  cambiar la grabación por un codificador propio sin huecos.
- Los cambios de calidad (ajustes o temperatura) se aplican en el siguiente clip. En
  temperatura CRITICAL se aplican de inmediato.
- Abrir o cerrar la app mientras graba reconecta la vista previa. Puede notarse un salto breve
  en el video en ese momento; revísalo en la prueba 3.
- La app está fija en horizontal y la orientación del video se toma al empezar a grabar.
- IA: la distancia se estima con el ancho típico de cada clase (un auto mide ~1,8 m), así que una
  camioneta ancha parece más cerca y una moto lejana puede no detectarse. El TTC no depende de
  ese ancho, solo de cuánto crece la caja.
- IA: el aviso necesita ~0,5 s de seguimiento del vehículo; no sirve para alguien que se cruza
  de golpe a muy corta distancia. Es una ayuda, no reemplaza mirar adelante.
- IA: de noche o con lluvia fuerte la detección empeora (el modelo es pequeño).
- Sin GPS (túneles, recién encendido) el aviso no puede saber tu velocidad y funciona igual,
  así que podría sonar a muy baja velocidad en esos momentos.

## Evaluación de la NPU (Snapdragon 8 Elite)

Se evaluó correr el modelo en la NPU (Hexagon) con LiteRT y se decidió **no incluirla en la Fase 2**:

- Necesita las librerías QNN de Qualcomm (`com.qualcomm.qti:qnn-runtime`, **~84 MB**, licencia
  propietaria de Qualcomm) además del plugin de LiteRT, y compilar el modelo en el celular la
  primera vez (o precompilarlo para el SM8750).
- YOLO11n a 640×384 es un modelo chico: en la GPU Adreno 830 con FP16 debería tardar pocos ms,
  muy por debajo de los 83 ms que permiten 12 fps. La NPU ahorraría algo de energía, no velocidad
  útil.
- Es más simple y mantenible con GPU + respaldo a CPU.

Si en la prueba la pantalla de rendimiento muestra que la IA calienta o gasta demasiado, el
siguiente paso es probar la NPU (con el modelo cuantizado a INT8) y medir el consumo comparando.

## Licencias

- Código de la app: del autor del proyecto.
- **YOLO11n (Ultralytics) es AGPL-3.0** (ver `third_party/ultralytics/`). Para uso personal no
  hay problema. Si algún día la app se distribuye a terceros, hay que publicar el código fuente
  completo bajo AGPL o comprar la licencia comercial de Ultralytics, o cambiar de modelo.
- LiteRT: Apache 2.0.
