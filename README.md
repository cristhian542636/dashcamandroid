# Dashcam Local

App Android de dashcam, **local-first**: todo el video, el GPS y los registros se quedan en el
celular. Pensada para un Samsung Galaxy S25 Ultra (Android 15, One UI 7) montado en el auto
mientras manejas, con el aire acondicionado encendido.

> Estado: **0.4.2** lista para probar en el auto. Incluye el *modo fresco* de 0.4.1 (menos calor,
> solo aviso de carril, video con fecha y hora) y el **mapa de calles sin Internet** de 0.4.2. Ver
> [0.4.1: modo fresco](#041-modo-fresco-menos-calor) y [0.4.2: mapa de calles](#042-mapa-de-calles-sin-internet).

## Qué hace (Fase 1)

- Graba de forma continua con la cámara principal trasera en **segmentos de 1 minuto**.
  1080p30 por defecto, 4K30 opcional, códec H.264 o H.265 y audio de la cabina (se puede apagar).
- **Grabación en bucle**: al pasar el límite (32 GB por defecto) borra los clips más antiguos
  que no estén protegidos. Los protegidos pueden ocupar hasta el 25% y nunca se borran solos.
- **Golpes y frenadas bruscas** (acelerómetro + GPS): protege el clip anterior, el actual y el
  siguiente, suena un aviso y registra el evento (hora, ubicación, velocidad, fuerza en g).
  También hay un botón **Proteger** en la pantalla y en la notificación.
- **Metadatos**: un punto GPS por segundo en la base de datos, un `.srt` (subtítulos) junto a
  cada clip y, opcionalmente, **fecha y hora** dibujadas dentro del video. La velocidad no se
  dibuja (desde 0.4.1): queda en el GPS guardado, el `.srt` y los informes PDF.
- **Protección térmica por etapas** (desde 0.4.1): primero atenúa la pantalla y frena el
  asistente, después baja la calidad del video, y en la última etapa sigue grabando en 720p en
  vez de detenerse. Registra la temperatura cada 30 s (exportable a CSV desde Ajustes).
- **Servicio en primer plano** con notificación fija (Proteger / Detener). Si Android lo mata,
  te avisa y la grabación se reanuda sola al volver a abrir la app.
- Galería con filtro de protegidos, reproductor, exportar a la Galería de Samsung y compartir.
- Pantalla encendida, **atenuada al mínimo** (por defecto desde 0.4.1: se atenúa sola al minuto)
  o apagada. La grabación sigue en todos los casos.

## Qué hace (Fase 2: IA en el celular)

> Desde 0.4.1 el **aviso de choque frontal viene apagado**: calentaba el celular y no aportaba en
> el tráfico de Lima. Sigue disponible en Opciones avanzadas como *en prueba*. Solo si lo activas
> se carga YOLO11n y aplica lo que sigue.

- **Detección en tiempo real** de autos, buses, camiones, motos, bicicletas, peatones y
  semáforos con **YOLO11n**, corriendo en la **GPU** del celular con LiteRT (respaldo a CPU).
- **Aviso de colisión frontal**: si un vehículo o peatón dentro de tu carril se acerca tan rápido
  que el choque sería en menos de 2 s (ajustable), suenan cuatro pitidos por los **parlantes del
  auto** (Bluetooth) o del celular. La música baja un momento, no se corta.
- Para evitar falsos avisos: solo cuenta lo que está en el trapecio de tu carril, exige que se
  acerque a más de 5,4 km/h, que tú vayas a más de 15 km/h (ajustable), 3 cuadros seguidos y
  5 s entre avisos. El tiempo a colisión sale de cómo crece la caja en el último segundo.
- **La grabación nunca espera a la IA**: la IA corre en su propio hilo con cuadros de 640×360
  (desde 0.4.1; YOLO trabaja a 640×384 con bandas) y descarta los que no alcanza a procesar.
  Máximo 12 cuadros/s con el aviso de choque; 5 con calor. Si la cámara no admite el análisis
  junto con la calidad de video elegida, se apaga el aviso antes que bajar la calidad.
- Cada aviso queda en la base de datos (tipo, hora, lugar, velocidad, TTC, distancia) asociado
  al clip, que además queda **protegido** (solo ese clip, no los tres como en un golpe).
- **Modo depuración**: cajas con clase, distancia estimada y TTC sobre la vista previa, y el
  trapecio verde del carril para calibrarlo.
- **Pantalla de rendimiento** (Ajustes → Rendimiento de la IA): fps de la IA, tiempo por cuadro,
  GPU/CPU, estado térmico, temperatura de la batería (gráfico de 2 h), consumo en mA/W y en %/hora.

## Qué hace (Fase 3: aviso de carril, viajes, informe y patentes)

**Aviso al manejar** (Ajustes → *Avisos al manejar*):
- **Salida de carril** (sobre 60 km/h, ajustable): detecta las líneas pintadas y avisa con dos
  tonos si te vas sobre una sin querer. Un cambio de carril completo no avisa dos veces; 10 s
  entre avisos. No usa la red neuronal: es visión clásica sobre la imagen, liviana.
- Los avisos de *semáforo en verde*, *el auto de adelante avanzó* y *exceso de velocidad por
  señales* se **eliminaron en 0.4.1** (con su modelo), para bajar el calor.

**Viajes** (botón *Viajes* en la pantalla de grabación):
- Cada vez que grabas se arma un viaje con distancia, duración en movimiento, velocidad media y
  máxima. Si paras menos de 5 minutos (un grifo, un semáforo largo), sigue siendo el mismo viaje.
- El recorrido se dibuja sobre un **mapa de calles que viene dentro de la app** (desde 0.4.2,
  sin Internet), coloreado por velocidad, con los eventos marcados. Se puede hacer zoom y tocar
  un evento. El botón *Mapa* abre ese punto en
  Google Maps (es la única forma en que una ubicación sale del celular, y solo si tú lo tocas).

**Informe de incidente (PDF)** (en cada evento, en el viaje o en el reproductor):
- Fecha, hora, lugar, velocidad, gráfico de velocidad de ±30 s, tres fotos del momento (−2 s,
  0 s, +2 s), el tramo del recorrido, las patentes leídas y la lista de clips con su **huella
  SHA-256** para demostrar que el video no se modificó.
- Se comparte como PDF solo o como ZIP con el PDF y los clips.

**Patentes** (solo en eventos, nunca en vivo):
- Después de un golpe, frenada brusca, aviso de colisión o bloqueo manual, cuando los clips ya se
  cerraron, la app revisa ±10 s a 4 cuadros/s, busca patentes y las lee. Junta las lecturas de
  varios cuadros y valida el formato peruano: **ABC-123**, **A1B-234** y motos **1234-5A**
  (corrige confusiones típicas como O/0).
- Corre en un hilo de baja prioridad y se pausa si el celular está caliente. Tarda del orden de
  un minuto por evento.
- En el reproductor se ven las patentes con su recorte y cuántos cuadros coincidieron. Hay un
  botón para leerlas a mano en cualquier evento (o volver a leerlas).
- **Patentes de todo un clip, sin evento (0.3.2):** en el reproductor, *Leer patentes de todo el
  clip* revisa el video completo a 3 cuadros/s y lista cada patente con su recorte y la hora en
  que se vio. *Informe del clip (PDF)* arma un informe de ese video: fecha, duración, lugar de
  inicio y final, velocidad máxima, imágenes de inicio/mitad/final, gráfico de velocidad,
  recorrido, todas las patentes con foto y la huella SHA-256 del clip. Un clip de 1 minuto tarda
  1 a 2 minutos en leerse.

## Interfaz (0.4.0: más simple y en palabras)

La versión 0.4.0 cambia solo la interfaz; grabación, IA, viajes, informes y patentes funcionan igual.

- **Grabación:** botón rojo grande que late mientras graba, "Grabando · 12:34", velocidad grande
  y píldoras con ícono y color en vez de números: *GPS*, *Temperatura normal / Algo caliente /
  Caliente*, *Guarda ~9 h* y el estado del aviso de carril. Abajo, botones con nombre: Inicio · Videos · Viajes · ● · Proteger · Oscurecer ·
  Ajustes. Los avisos salen como tarjetas grandes con ícono, color y vibración.
- **Hoy (Inicio):** saludo, botón *Empezar a manejar*, tu semana (km, tiempo, salidas de carril,
  frenadas, golpes), el último viaje con su recorrido y los videos con eventos recientes.
- **Mis videos:** agrupados por día (Hoy, Ayer, "Lunes 8 de diciembre"), miniaturas grandes con
  íconos de golpe, frenada, carril, patentes y *Protegido*, y filtros *Todos · Protegidos · Con
  eventos · Con patentes*.
- **Reproductor:** línea de tiempo con un punto de color por evento (tocarlo salta a ese momento),
  botones grandes *Proteger, Compartir, Leer patentes, Informe PDF, A la Galería, Eliminar*, la
  lista "Qué pasó en este video" y los datos técnicos plegados en *Detalles técnicos*. *Informe
  PDF* en un video sin eventos lee las patentes de todo el video y arma su informe.
- **Mis viajes:** resumen de la semana, el mes o todo, y tarjetas por día con mini recorrido, km,
  minutos y los íconos de lo que pasó.
- **Ajustes en palabras:** *Calidad de video Normal / Alta / Máxima*, *Sensibilidad a golpes Baja
  / Media / Alta*, el aviso de carril con una línea de explicación y un botón **Escuchar**. Todo lo técnico (resolución, códec, bitrate,
  umbrales en g, calibración del carril, depuración, rendimiento, CSV) quedó en **Opciones
  avanzadas**. Si cambias algo allí, el nivel simple dice *Personalizada*.

| Nivel | Equivale a |
|---|---|
| Calidad Normal | 1080p, H.264, bitrate automático |
| Calidad Alta | 1080p, H.265 (si el celular lo soporta), 24 Mbps |
| Calidad Máxima | 4K, H.265 (si lo soporta), bitrate automático |
| Golpes Baja / Media / Alta | golpe 3,5 / 2,5 / 1,8 g · frenada 0,8 / 0,6 / 0,45 g |

- **Bienvenida paso a paso:** un permiso por pantalla, con su ícono y para qué sirve; al
  concederlo pasa solo al siguiente. Solo la cámara es obligatoria.

## 0.4.1: modo fresco (menos calor)

En un viaje real de 40 minutos el celular se calentó tanto que Samsung cerró la app y no dejó
abrir otras hasta enfriarse. La 0.4.1 quita todo lo que calentaba y no aportaba:

| Antes (0.4.0) | Ahora (0.4.1) |
|---|---|
| Fecha, hora **y velocidad** dibujadas en el video | Solo **fecha y hora** (`2026-12-13 20:31:05`). La velocidad sigue en el GPS guardado, el `.srt` y los informes PDF |
| YOLO11n analizando 12 cuadros/s a 1280×720 todo el tiempo | Sin YOLO. Solo el **aviso de carril**, a 640×360, máximo 5 cuadros/s, y **solo desde ~55 km/h con GPS** (en la ciudad queda en espera, sin analizar nada) |
| Aviso de choque frontal encendido | Apagado. En Opciones avanzadas como *en prueba (calienta más)* |
| Señales de velocidad, semáforo en verde, "el auto avanzó" | Eliminados (código y modelo) |
| Pantalla encendida con vista previa | Se **atenúa sola al minuto** de grabar y suelta la vista previa de la cámara. Tocarla la despierta 20 s |
| Detenerse en EMERGENCY | **Nunca se detiene por calor**: protección por etapas (abajo) |

**Protección por etapas** (el estado térmico lo da Android; el *margen térmico* adelanta las dos
primeras etapas antes de que Android avise):

| Etapa | Qué hace la app |
|---|---|
| Tibio (LIGHT) | Pantalla atenuada aunque elegiste *Encendida*; carril a 2 cuadros/s |
| Caliente (MODERATE) | Aviso de carril en pausa (avisa una vez); la grabación sigue igual |
| Muy caliente (SEVERE) | Video un escalón abajo (4K → 1080p30, 1080p30 → 1080p24) |
| Crítico (CRITICAL) | Dos escalones abajo |
| Emergencia (EMERGENCY) | La calidad más baja (720p24), **pero sigue grabando** |
| Apagado (SHUTDOWN) | El celular se apaga: la app cierra el clip para no perderlo |

Al enfriarse, la calidad vuelve de a un escalón cada 2 minutos.

**Carga + calor:** si el celular está caliente (batería ≥ 40 °C o etapa *Caliente*) y cargando,
la app avisa una vez por viaje: conviene un cargador normal, sin carga rápida (ver
[Configuración de Samsung](#configuración-de-samsung-one-ui-7)).

> Si Samsung decide por su cuenta cerrar la cámara por temperatura (su propia protección), la
> app no lo puede impedir; las etapas buscan que el celular nunca llegue a ese punto.

## Privacidad

- Los clips se guardan en la carpeta privada de la app
  (`Android/data/dev.localdashcam/files/Movies/clips`). No aparecen en la Galería ni se
  sincronizan con OneDrive / Samsung Cloud. **Se borran si desinstalas la app.**
- La app no tiene permiso de Internet y el respaldo en la nube está desactivado.
- El modelo de IA va dentro del APK y analiza los cuadros en memoria: no se guardan imágenes
  aparte ni se envía nada. Se quitó de LiteRT el módulo que descarga modelos desde Google Play.
- El recorrido se dibuja sobre el mapa de calles que viene dentro del APK: no se descarga nada.
  Solo el botón *Mapa* manda un punto a Google Maps, y solo cuando lo tocas. El PDF y el ZIP se crean en la carpeta privada y salen
  del celular solo si tú los compartes.
- **Las patentes son datos personales de terceros.** Se leen solo alrededor de eventos, se guardan
  solo en el celular (recortes en la carpeta privada de la app) y conviene compartirlas solo para
  un reclamo al seguro o una denuncia. Se puede apagar en Ajustes → *Patentes*.
- "Exportar a Galería" copia el clip a `Movies/DashcamLocal`. Desde ahí la Galería podría
  sincronizarlo si tienes la sincronización activada.

## Estructura

```
core/   Lógica pura en Kotlin/JVM, con pruebas unitarias:
        bucle de almacenamiento, detector de impacto, bloqueo de segmentos,
        política térmica, formato de metadatos/SRT, y en la Fase 2:
        preproceso de cuadros, decodificación YOLO, seguimiento, colisión
        frontal, sonido del aviso y consumo de batería; en la Fase 3: viajes,
        proyección del recorrido, carril y formato de patentes de Perú; en 0.4.2:
        map/ (lectura del mapa de calles, detalle según el zoom y nombres).
app/    App Android:
        recording/  servicio, cámara (CameraX), segmentos, superposición, notificaciones
        ai/         modelo YOLO11n (LiteRT, solo con el aviso de choque) y el analizador de cuadros
        trips/      viajes a partir del GPS
        report/     informe de incidente en PDF
        plates/     lectura de patentes sobre los clips de un evento (ONNX Runtime)
        map/        carga del mapa de calles y su dibujo (pantalla y PDF)
        alert/      sonido del aviso de colisión
        sensors/    GPS, acelerómetro, estado térmico
        storage/    carpeta de clips, limpieza en bucle, exportar/compartir
        data/       Room (clips, GPS, eventos, temperaturas) y ajustes (DataStore)
        ui/         pantallas en Compose: grabación, Hoy, Mis videos, reproductor, viajes,
                    ajustes, bienvenida, rendimiento; common/ tiene los componentes y textos
                    amigables (Friendly, EventLook)
tools/  Exportación reproducible del modelo (export_model.sh, verify_model.py),
        descarga de los modelos de patentes (plates/fetch_models.sh) y armado del
        mapa de calles (map/build_map.py)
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
| ONNX Runtime Android 1.32 | Solo para patentes: corre los modelos ONNX tal como se publican (el detector trae la NMS dentro del grafo y no se convierte bien a LiteRT). CPU, sin red. |
| `PdfDocument` / `PdfRenderer` (del sistema) | Crear y previsualizar el informe sin librerías externas. |
| JUnit 5 | Pruebas de la lógica pura. |
| Robolectric + Roborazzi (solo pruebas) | Dibujar las pantallas en la computadora con datos de ejemplo y guardar capturas, para revisar el diseño sin el celular. No van en el APK. |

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

Capturas de las pantallas con datos de ejemplo (sin celular) y pruebas de los niveles de ajustes:

```bash
./gradlew :app:testDebugUnitTest
```

Las capturas quedan en `app/build/outputs/roborazzi/build/screenshots/`.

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

Al abrir la app aparece la **bienvenida paso a paso** (a la izquierda la lista de pasos, a la
derecha el paso actual):

1. **Cámara** (obligatoria), **Micrófono**, **Ubicación** ("Mientras la app está en uso" +
   "Ubicación precisa") y **Notificaciones**. Cada uno se puede saltar con *Ahora no*, salvo la
   cámara. Si Android ya no muestra el diálogo, *Abrir los ajustes de la app*.
2. **Que Android no la detenga**: acepta "Permitir" en el diálogo.
3. **Ajuste de Samsung**: los pasos de la sección siguiente.

Se vuelve a abrir desde Ajustes → *Revisar permisos y batería*.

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
5. **Menos calor al cargar** (recomendado desde 0.4.1): Ajustes → Batería → **Más ajustes de
   batería** → apaga **Carga rápida** (y *Carga súper rápida* si aparece). En el auto, un
   cargador normal de 10–15 W alcanza para grabar con la pantalla atenuada y calienta mucho
   menos. Si tienes *Proteger batería*, puede quedar activado.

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
3. Abre uno: se debe ver la fecha y hora abajo a la izquierda (desde 0.4.1, sin velocidad; la
   velocidad está en los subtítulos del `.srt` y en los informes).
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
  Desde 0.4.1 ver también las pruebas 28–32.
- Ajustes → **Exportar registro de temperaturas (CSV)** y envíamelo para ajustar la política.

### 8. Recuperación
- Mientras graba: Ajustes del celular → Aplicaciones → Dashcam Local → **Forzar detención**.
- Vuelve a abrir la app: debe mostrar "Grabación reanudada" y seguir grabando. El clip
  interrumpido aparece marcado como dañado.

### 9. Rutina
- Configura la Rutina, apaga el Bluetooth y enciéndelo de nuevo en el auto: la app debe
  abrirse y empezar a grabar (también con el celular bloqueado).

### Fase 2: IA y aviso de colisión

> Desde 0.4.1 estas pruebas (10–15) solo aplican si activas *Aviso de choque frontal (en
> prueba)* en Opciones avanzadas. No hace falta hacerlas.

**10. En casa (5 minutos).**
- Ajustes → *Probar sonido del aviso*: con el celular conectado al auto por Bluetooth tiene que
  sonar por los parlantes del auto, también con música puesta (la música baja un momento).
- Activa *Modo depuración* y apunta la cámara a la calle o a una pantalla con video de tráfico:
  deben aparecer cajas (celeste = fuera de tu carril, amarillo = en tu carril).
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

### Fase 3: aviso de carril, viajes, informe y patentes

(Las pruebas 16, 17, 19 y 23 eran de señales, semáforo y rendimiento con todo encendido; se
quitaron en 0.4.1.)

**18. Salida de carril (autopista, más de 60 km/h).** Acércate despacio a la línea de tu carril sin
poner la direccional: deben sonar **dos tonos graves**. Un cambio de carril normal también
avisa (la app no ve la direccional), pero solo una vez. Anota avisos falsos (curvas, líneas
borradas, de noche).

**20. Viajes.** Después de manejar, abre *Viajes* (ícono de ruta): debe aparecer el viaje con
distancia, tiempo y velocidades, el recorrido dibujado con colores y los eventos marcados. Toca
un evento → *Mapa* debe abrir Google Maps en ese punto. Una parada de menos de 5 minutos no debe
cortar el viaje.

**21. Informe de incidente.** Haz un bloqueo manual estacionado detrás de un auto con la patente
visible (a 2–5 m). Detén la grabación (para que el clip se cierre) y abre el clip en la Galería:
- Debe decir *Leyendo patentes… %* y al rato mostrar la patente con su recorte. Anota si la leyó
  bien y cuánto tardó.
- *Informe de incidente (PDF)*: revisa las fotos, el gráfico, el tramo del recorrido, la patente
  y los SHA-256. Prueba *Compartir PDF* y *Compartir ZIP* (por ejemplo, a ti mismo por WhatsApp).

**22. Patentes en movimiento.** En un trayecto con tráfico lento, haz un bloqueo manual con autos
adelante. Anota cuántas patentes leyó bien, cuántas mal y cuántas no leyó. De noche, prueba
también una.

### 0.4.0: interfaz nueva

**24. Primer vistazo (en casa).** Abre la app: con los permisos ya dados va directo a la cámara.
Toca cada botón de abajo (Inicio, Videos, Viajes, Ajustes) y vuelve. Anota cualquier texto
cortado, botón difícil de tocar o pantalla que se vea mal en el soporte.

**25. Manejando.** Revisa de un vistazo, sin quitar la vista del camino más de un segundo: ¿se
leen bien la velocidad y las píldoras (GPS, temperatura, espacio, aviso de carril)? Cuando
salga un aviso, ¿la tarjeta y la vibración se notan?

**26. Mis videos y reproductor.** Prueba los filtros *Con eventos* y *Con patentes*. En un video
con evento, toca el punto de color de la línea de tiempo: debe saltar a ese momento. Prueba
*Informe PDF* en un video **sin** eventos: debe leer las patentes y abrir el informe.

**27. Ajustes simples.** Toca *Escuchar* en cada aviso (con el auto conectado por Bluetooth). Cambia
*Calidad de video* a *Alta* y graba un clip: en Opciones avanzadas debe verse 1080p, H.265, 24
Mbps. Vuelve a *Normal* después.

### 0.4.1: modo fresco

**28. Pantalla atenuada (en casa, 3 minutos).** Empieza a grabar sin tocar nada: al minuto la
pantalla debe ponerse negra con la hora y "Sigue grabando". Tócala: vuelve la cámara y a los 20 s
sin tocar se atenúa de nuevo. Después revisa en Mis videos que el clip **no tenga cortes ni
saltos** en el momento en que la pantalla se atenuó o despertó (mira la hora dibujada).

**29. Video sin velocidad.** Abre un clip: abajo a la izquierda solo debe verse la fecha y la
hora. Abre su *Informe PDF*: la velocidad debe aparecer en el gráfico.

**30. Carril solo en carretera.** En la ciudad, debajo de ~55 km/h, la píldora debe decir
*Carril: desde 60 km/h* (en espera). En la Vía Expresa o Panamericana, sobre 60 km/h, debe
cambiar a *Vigilando el carril*. Acércate despacio a la línea sin direccional: dos tonos graves.

**31. Viaje largo con calor (60 minutos o más, el mismo recorrido del día que se calentó).**
Con el soporte y el cargador de siempre y el aire acondicionado como siempre:
- La grabación **no debe detenerse**. Anota si viste avisos de "Celular caliente…" o
  "Temperatura alta: grabando en…" y a qué minuto.
- Si el cargador es de carga rápida, debe salir una vez el aviso de *Celular caliente y
  cargando*. Prueba otro día con la carga rápida apagada (Configuración de Samsung, paso 5).
- Al llegar: Ajustes → Opciones avanzadas → **Exportar registro de temperaturas (CSV)** y
  envíamelo junto con el de 0.4.0 si lo tienes, para comparar.

**32. Samsung no bloquea.** Al terminar el viaje largo, abre la cámara de Samsung y otra app: no
debe aparecer el aviso de Samsung de que el celular está demasiado caliente.

### 0.4.2: mapa de calles

**33. Viaje en el mapa.** Abre *Viajes* y un viaje: el recorrido debe verse sobre las calles, y
caer encima de las avenidas por donde pasaste (el GPS puede correrse unos metros). Arriba a la
derecha, *© OpenStreetMap · Overture*. La primera vez el mapa puede tardar 1–2 segundos.

**34. Zoom y nombres.** Pellizca para acercar: deben aparecer más calles y sus nombres. Muévete
con un dedo y toca dos veces para volver. Anota si se traba.

**35. Huecos sin GPS.** Si pasaste por un túnel o un paso a desnivel largo, ese tramo debe verse
como una línea gris punteada que une el antes y el después (no cortado).

**36. Informe PDF.** Abre el informe de un evento y el *Informe PDF* de un clip: el recuadro
*Recorrido* debe tener las calles de fondo con nombres. Imprímelo o ábrelo en la computadora y
mira si se lee bien.

### Registros técnicos (opcional)

Con el cable conectado:

```bash
adb logcat -s RecordingService SegmentLoop CameraPipeline LoopCleaner OverlayRenderer \
  ObjectDetector DetectionRunner AlertPlayer TripRecorder PlateScanner
```

### Qué contarme después de probar
- Segundos perdidos entre clips.
- Falsos positivos o golpes/frenadas no detectados (con los umbrales que usaste).
- El CSV de temperaturas y si viste avisos térmicos.
- Cualquier corte de la grabación (hora aproximada) y en qué modo de pantalla estabas.
- Fase 2: avisos falsos (hora y qué había adelante), avisos que no sonaron, si suena bien por
  el auto, los números de la pantalla de rendimiento y si vista previa o video se ven distintos.
- Fase 3: avisos de carril falsos, patentes leídas bien/mal/no leídas, y si el viaje y el
  informe se ven bien.
- 0.4.0: qué pantalla o texto sigue pareciendo técnico o confuso, y qué te gustaría ver en Hoy.
- 0.4.1: si la grabación se detuvo o no, a qué minuto salió cada aviso de calor, el CSV de
  temperaturas, si el cargador es de carga rápida, y si el video tiene cortes al atenuarse.
- 0.4.2: si el recorrido cae sobre las calles correctas, si los nombres se leen, si el zoom va
  fluido y cuánto tarda en aparecer el mapa la primera vez.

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
- Carril: necesita líneas pintadas visibles; con líneas borradas, lluvia, de noche o en curvas
  cerradas puede no verlas. No sabe si pusiste la direccional. Sin GPS (túneles) queda en espera.
- Pantalla atenuada: al atenuarse o despertar, la cámara suelta o retoma la vista previa. Si en
  la prueba 28 ves un salto en el video en ese momento, cuéntamelo.
- Patentes: el OCR (fast-plate-ocr) se entrenó con placas de muchos países pero **no lista Perú**.
  Se probó con placas peruanas sintéticas (≈92 % exactas sin corrección), no con fotos reales:
  la precisión real se mide en las pruebas 21–22. Placas a más de ~8–10 m, de noche, sucias o
  movidas suelen no leerse. Las placas antiguas o especiales que no siguen ABC-123 / A1B-234 /
  1234-5A se descartan.
- Patentes: hay que detener la grabación o esperar a que se cierre el clip del evento para que se
  lean; si la app se cierra antes, se retoman al volver a abrirla.
- Mapa: trae todas las calles de Lima y Callao, pero del resto del Perú solo las carreteras
  principales; en otra ciudad verás la carretera de llegada y no sus calles. Es una foto de
  OpenStreetMap de diciembre de 2026: una calle nueva o un cambio de sentido no aparece hasta
  que se vuelva a armar (`tools/map/build_map.py`). No muestra el sentido de las calles ni
  lugares (grifos, comisarías).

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

## 0.4.2: mapa de calles (sin Internet)

Antes el recorrido era una línea sola sobre fondo blanco. Desde 0.4.2 la app trae **dentro del
APK** un mapa de calles (3,1 MB) armado con datos de OpenStreetMap (vía Overture Maps):

- **Lima y Callao**: todas las pistas para autos, de Ancón a Pucusana y del mar a Chosica,
  con sus nombres (*Av.*, *Jr.*, *Ca.* abreviados).
- **Resto del Perú**: autopistas, troncales y vías principales (Panamericana, Carretera Central,
  Interoceánica…), para viajes fuera de Lima.

Dónde se ve:
- **Detalle del viaje**: calles en gris, carreteras en ámbar, la ruta encima. Al acercar con
  los dedos aparecen las calles chicas y sus nombres (todas las calles, sin encimarse).
- **Miniaturas** de Hoy y Mis viajes: las avenidas de fondo.
- **Informe de incidente y del clip (PDF)**: el recuadro *Recorrido* con calles y nombres,
  en grises claros para imprimir.
- Los tramos **sin GPS** por más de 1 minuto (túneles, edificios altos) se unen con una línea
  **gris punteada** en vez de cortar el recorrido.

Nada se descarga: el mapa viene en la app y la app sigue sin permiso de Internet.

## Licencias

- Código de la app: del autor del proyecto.
- **YOLO11n (Ultralytics) es AGPL-3.0** (ver `third_party/ultralytics/`). Para uso personal no
  hay problema. Si algún día la app se distribuye a terceros, hay que publicar el código fuente
  completo bajo AGPL o comprar la licencia comercial de Ultralytics, o cambiar de modelo.
- LiteRT: Apache 2.0.
- **Mapa de calles: © OpenStreetMap contributors, Overture Maps Foundation, licencia ODbL**
  (ver `third_party/overture/NOTICE.md`). La app muestra la atribución en cada mapa.
- Modelos de patentes: detector de open-image-models y OCR de fast-plate-ocr, ambos **MIT**
  (ver `third_party/open-image-models/` y `third_party/fast-plate-ocr/`). ONNX Runtime: MIT.
