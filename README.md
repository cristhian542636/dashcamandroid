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
- **La grabación nunca espera a la IA**: la IA corre en su propio hilo con cuadros de 1280×720
  (desde la Fase 3, para leer señales lejanas; YOLO trabaja a 640×384) y descarta los que no alcanza a procesar. Máximo 12 cuadros/s; 5 con aviso térmico
  MODERATE y en pausa desde CRITICAL. Si la cámara no admite IA junto con la calidad de video
  elegida, se apaga la IA antes que bajar la calidad.
- Cada aviso queda en la base de datos (tipo, hora, lugar, velocidad, TTC, distancia) asociado
  al clip, que además queda **protegido** (solo ese clip, no los tres como en un golpe).
- **Modo depuración**: cajas con clase, distancia estimada y TTC sobre la vista previa, y el
  trapecio verde del carril para calibrarlo.
- **Pantalla de rendimiento** (Ajustes → Rendimiento de la IA): fps de la IA, tiempo por cuadro,
  GPU/CPU, estado térmico, temperatura de la batería (gráfico de 2 h), consumo en mA/W y en %/hora.

## Qué hace (Fase 3: más avisos, viajes, informe, señales y patentes)

**Más avisos al manejar** (cada uno se puede apagar en Ajustes → *Avisos al manejar*):
- **Salida de carril** (sobre 60 km/h, ajustable): detecta las líneas pintadas y avisa con dos
  tonos si te vas sobre una sin querer. Un cambio de carril completo no avisa dos veces; 10 s
  entre avisos.
- **Semáforo en verde**: si estás detenido frente a un semáforo en rojo y cambia a verde sin que
  arranques, suena un "ding-dong" suave.
- **El auto de adelante avanzó**: detenido detrás de otro auto, si este se aleja y tú sigues
  quieto, avisa. Una vez por detención.
- **Límite de velocidad por señales** (señal R-30 de Perú, 15 a 120 km/h, con "KPH" o "km/h"): la
  app busca anillos rojos a la derecha y arriba del camino, lee el número y muestra **el límite
  vigente en una señal redonda** arriba a la derecha. Si vas por encima del límite **más 5 km/h**
  (ajustable 0–15) durante 3 s, suena un aviso y queda el evento *Exceso de velocidad*. Vuelve a
  avisar solo después de bajar del límite. El límite se olvida tras 3 km sin ver otra señal.

**Viajes** (botón *Viajes* en la pantalla de grabación):
- Cada vez que grabas se arma un viaje con distancia, duración en movimiento, velocidad media y
  máxima. Si paras menos de 5 minutos (un grifo, un semáforo largo), sigue siendo el mismo viaje.
- El recorrido se dibuja **sin mapa** (la app no tiene Internet), coloreado por velocidad, con los
  eventos marcados. Se puede hacer zoom y tocar un evento. El botón *Mapa* abre ese punto en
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
  con la señal del límite al lado (se pone roja si te pasas) y píldoras con ícono y color en vez
  de números: *GPS*, *Temperatura normal / Algo caliente / Caliente*, *Guarda ~9 h* y *Asistente
  activo*. Abajo, botones con nombre: Inicio · Videos · Viajes · ● · Proteger · Oscurecer ·
  Ajustes. Los avisos salen como tarjetas grandes con ícono, color y vibración.
- **Hoy (Inicio):** saludo, botón *Empezar a manejar*, tu semana (km, tiempo, excesos, frenadas,
  golpes), el último viaje con su recorrido y los videos con eventos recientes.
- **Mis videos:** agrupados por día (Hoy, Ayer, "Lunes 8 de diciembre"), miniaturas grandes con
  íconos de golpe, frenada, exceso, patentes y *Protegido*, y filtros *Todos · Protegidos · Con
  eventos · Con patentes*.
- **Reproductor:** línea de tiempo con un punto de color por evento (tocarlo salta a ese momento),
  botones grandes *Proteger, Compartir, Leer patentes, Informe PDF, A la Galería, Eliminar*, la
  lista "Qué pasó en este video" y los datos técnicos plegados en *Detalles técnicos*. *Informe
  PDF* en un video sin eventos lee las patentes de todo el video y arma su informe.
- **Mis viajes:** resumen de la semana, el mes o todo, y tarjetas por día con mini recorrido, km,
  minutos y los íconos de lo que pasó.
- **Ajustes en palabras:** *Calidad de video Normal / Alta / Máxima*, *Sensibilidad a golpes Baja
  / Media / Alta*, *¿Cuándo avisar del choque? Antes / Normal / Justo a tiempo*, cada aviso con
  una línea de explicación y un botón **Escuchar**. Todo lo técnico (resolución, códec, bitrate,
  umbrales en g, calibración del carril, depuración, rendimiento, CSV) quedó en **Opciones
  avanzadas**. Si cambias algo allí, el nivel simple dice *Personalizada*.

| Nivel | Equivale a |
|---|---|
| Calidad Normal | 1080p, H.264, bitrate automático |
| Calidad Alta | 1080p, H.265 (si el celular lo soporta), 24 Mbps |
| Calidad Máxima | 4K, H.265 (si lo soporta), bitrate automático |
| Golpes Baja / Media / Alta | golpe 3,5 / 2,5 / 1,8 g · frenada 0,8 / 0,6 / 0,45 g |
| Aviso de choque Antes / Normal / Justo | 2,5 / 2,0 / 1,5 s antes del choque estimado |

- **Bienvenida paso a paso:** un permiso por pantalla, con su ícono y para qué sirve; al
  concederlo pasa solo al siguiente. Solo la cámara es obligatoria.

## Privacidad

- Los clips se guardan en la carpeta privada de la app
  (`Android/data/dev.localdashcam/files/Movies/clips`). No aparecen en la Galería ni se
  sincronizan con OneDrive / Samsung Cloud. **Se borran si desinstalas la app.**
- La app no tiene permiso de Internet y el respaldo en la nube está desactivado.
- El modelo de IA va dentro del APK y analiza los cuadros en memoria: no se guardan imágenes
  aparte ni se envía nada. Se quitó de LiteRT el módulo que descarga modelos desde Google Play.
- Fase 3: el recorrido se dibuja sin mapa y sin Internet. Solo el botón *Mapa* manda un punto a
  Google Maps, y solo cuando lo tocas. El PDF y el ZIP se crean en la carpeta privada y salen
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
        proyección del recorrido, carril, semáforo/auto que avanza, señales de
        velocidad (anillos rojos y límite vigente) y formato de patentes de Perú.
app/    App Android:
        recording/  servicio, cámara (CameraX), segmentos, superposición, notificaciones
        ai/         modelo YOLO11n (LiteRT), clasificador de señales y el analizador de cuadros
        trips/      viajes a partir del GPS
        report/     informe de incidente en PDF
        plates/     lectura de patentes sobre los clips de un evento (ONNX Runtime)
        alert/      sonido del aviso de colisión
        sensors/    GPS, acelerómetro, estado térmico
        storage/    carpeta de clips, limpieza en bucle, exportar/compartir
        data/       Room (clips, GPS, eventos, temperaturas) y ajustes (DataStore)
        ui/         pantallas en Compose: grabación, Hoy, Mis videos, reproductor, viajes,
                    ajustes, bienvenida, rendimiento; common/ tiene los componentes y textos
                    amigables (Friendly, EventLook)
tools/  Exportación reproducible del modelo (export_model.sh, verify_model.py),
        entrenamiento del clasificador de señales (speed_signs/) y descarga de los
        modelos de patentes (plates/fetch_models.sh)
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

### Fase 3: avisos, viajes, informe, señales y patentes

**16. Señales de velocidad (en casa).** Con *Modo depuración* activado, apunta la cámara a la foto
de las señales en otra pantalla o impresa: cada anillo rojo debe tener un cuadro blanco con el
número leído y el porcentaje (p. ej. `40 97%`). Después de dos lecturas iguales aparece la señal
redonda con el límite arriba a la derecha.

**17. Señales en la calle (20–30 minutos).** Maneja por calles con señales de velocidad máxima.
Anota cuántas viste tú y cuántas leyó la app (la señal redonda cambia), y si leyó alguna mal.
Pasar sobre el límite + 5 km/h por 3 s debe hacer sonar **tres pitidos cortos**; la señal se pone
roja. Con el modo depuración apagado. **No aceleres para probarlo si no es seguro.**

**18. Salida de carril (autopista, más de 60 km/h).** Acércate despacio a la línea de tu carril sin
poner la direccional: deben sonar **dos tonos graves**. Un cambio de carril normal también
avisa (la app no ve la direccional), pero solo una vez. Anota avisos falsos (curvas, líneas
borradas, de noche).

**19. Semáforo y auto de adelante.** Detenido en un rojo, espera sin arrancar cuando cambie a
verde: debe sonar un "ding-dong" suave. Detenido detrás de otro auto, deja que avance unos metros: el
mismo aviso. Si te distraes con frecuencia en semáforos es útil; si suena de más, se apaga en
Ajustes.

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

**23. Rendimiento con todo encendido.** Tras 30–60 minutos, mira la pantalla de rendimiento:
*Búsqueda de señales* (ms), *Cuadro analizado* (debería ser 1280x720), fps de la IA, temperatura
y %/hora. Compáralo con la Fase 2.

### 0.4.0: interfaz nueva

**24. Primer vistazo (en casa).** Abre la app: con los permisos ya dados va directo a la cámara.
Toca cada botón de abajo (Inicio, Videos, Viajes, Ajustes) y vuelve. Anota cualquier texto
cortado, botón difícil de tocar o pantalla que se vea mal en el soporte.

**25. Manejando.** Revisa de un vistazo, sin quitar la vista del camino más de un segundo: ¿se
leen bien la velocidad, el límite y las píldoras (GPS, temperatura, espacio, asistente)? Cuando
salga un aviso, ¿la tarjeta y la vibración se notan?

**26. Mis videos y reproductor.** Prueba los filtros *Con eventos* y *Con patentes*. En un video
con evento, toca el punto de color de la línea de tiempo: debe saltar a ese momento. Prueba
*Informe PDF* en un video **sin** eventos: debe leer las patentes y abrir el informe.

**27. Ajustes simples.** Toca *Escuchar* en cada aviso (con el auto conectado por Bluetooth). Cambia
*Calidad de video* a *Alta* y graba un clip: en Opciones avanzadas debe verse 1080p, H.265, 24
Mbps. Vuelve a *Normal* después.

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
- Fase 3: señales vistas vs. leídas (y lecturas equivocadas), avisos de carril falsos, si los
  avisos de semáforo/auto de adelante sirven o molestan, patentes leídas bien/mal/no leídas, y
  si el viaje y el informe se ven bien.
- 0.4.0: qué pantalla o texto sigue pareciendo técnico o confuso, y qué te gustaría ver en Hoy.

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
- Señales: solo lee la señal R-30 de velocidad máxima (anillo rojo con número). No conoce los
  límites que no están señalizados (p. ej. 60 km/h en avenidas, 30 km/h en zona escolar) ni las
  señales electrónicas, y busca solo a la derecha y arriba del camino. Las señales sucias,
  descoloridas, tapadas o muy pequeñas (más de ~40 m) pueden no leerse. El clasificador se
  entrenó con imágenes sintéticas y se validó con tu foto, no con miles de señales reales.
- Señales: el límite dura hasta la próxima señal o 3 km; si giras a otra calle sin señal, puede
  quedar el límite anterior.
- Carril: necesita líneas pintadas visibles; con líneas borradas, lluvia, de noche o en curvas
  cerradas puede no verlas. No sabe si pusiste la direccional.
- Patentes: el OCR (fast-plate-ocr) se entrenó con placas de muchos países pero **no lista Perú**.
  Se probó con placas peruanas sintéticas (≈92 % exactas sin corrección), no con fotos reales:
  la precisión real se mide en las pruebas 21–22. Placas a más de ~8–10 m, de noche, sucias o
  movidas suelen no leerse. Las placas antiguas o especiales que no siguen ABC-123 / A1B-234 /
  1234-5A se descartan.
- Patentes: hay que detener la grabación o esperar a que se cierre el clip del evento para que se
  lean; si la app se cierra antes, se retoman al volver a abrirla.
- El recorrido no tiene mapa de fondo (sin Internet). Para ver el lugar exacto está el botón Mapa.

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
- Modelos de patentes: detector de open-image-models y OCR de fast-plate-ocr, ambos **MIT**
  (ver `third_party/open-image-models/` y `third_party/fast-plate-ocr/`). ONNX Runtime: MIT.
- Clasificador de señales (`speed_sign_32.tflite`): entrenado para este proyecto con
  `tools/speed_signs/train_speed_signs.py`. Las tipografías usadas solo para generar las imágenes
  de entrenamiento (Overpass, Barlow Condensed, Roboto Condensed, Archivo Narrow, DejaVu,
  Liberation) son OFL / libres y no van dentro del APK.
