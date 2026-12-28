# Stone — herramientas MCP para agentes

Las herramientas de Stone solo llegan a **Arka (Gateway Hub)**, por **IPC nativo de Android firmado**. Stone no abre puertos ni tiene enlace público, relay ni tokens: un agente externo (Claude, ChatGPT…)
entra por Arka, y Arka reparte cada llamada a Stone por IPC.

## Conectar

1. En **Stone › Ajustes › Conexión IPC con Gateway Hub**, enciende el interruptor (o actívalo desde Arka).
2. Abre Stone para que la biblioteca y el reproductor estén listos (sin pantalla, las acciones responden `STONE_CLOSED`).
3. Arka habla JSON-RPC 2.0 con `content://<paquete>.hublink`: `initialize`, `tools/list`, `tools/call`.

## Flujo recomendado

1. `stone_help` (opcional: `query` = "ecualizador", "cola", "brillo"…) para encontrar la herramienta.
2. `library_search` para obtener los `id` de canciones.
3. `player_play_song`, `player_queue_next`, `playlist_add_songs`… con esos `id`.
4. `player_state` para confirmar.

Atajo para Lucía («pon New Americana»): `player_play_by_title` con `titulo` (y opcionales `volumen`, `ecualizador`,
`segundoPlano`) busca, ajusta y reproduce en una llamada. Si hay varias con ese título responde `status=ambiguous` con
`matches`; se vuelve a llamar con `idPista`. Códigos: `TRACK_NOT_FOUND`, `AMBIGUOUS_TITLE`, `VOLUME_REJECTED`, `PLAYBACK_FAILED`.
5. Si una herramienta falla: `stone_troubleshoot code=CODIGO` explica la causa y los pasos;
   `stone_activity onlyErrors=true` muestra los últimos fallos (se guardan aunque Stone se cierre).

### Letras y géneros de muchas canciones

limpiar título → buscar → validar artista/duración/versión → guardar → anotar `batchId`.

1. `metadata_prepare_write`: Android pide permiso una sola vez para todos los archivos.
2. `metadata_rename stripExtras=true dryRun=true`: deja solo el nombre real (quita `lyrics`, `official video`,
   `slowed + reverb`, `| canal`…; conserva remix, live, acoustic, sped up). Luego sin `dryRun`.
3. `metadata_fetch_lyrics` de 5-10 canciones. Stone lee las etiquetas actuales del archivo: no hace falta
   `library_rescan` entre editar y buscar.
4. `LOW_CONFIDENCE`: comparar artista, álbum, duración y versión; guardar con `choices`.
5. Géneros: `metadata_suggest_tags_many onlyMissing=genre`; solo escribe con confianza ≥ 0.8, el resto vuelve
   con `needsReview=true`.

`stone_troubleshoot code=WORKFLOW_LYRICS` (o `WORKFLOW_GENRES`, `WORKFLOW_BULK`) devuelve estos pasos al agente.

## Herramientas por categoría

- **player**: `state`, `play`, `pause`, `next`, `previous`, `seek`, `set_speed`, `set_volume`,
  `play_song`, `play_songs`, `queue_next`, `queue`, `queue_play`, `queue_move`, `queue_remove`,
  `queue_clear`, `set_shuffle`, `set_repeat`, `set_favorite`, `sleep_timer`, `sleep_timer_extend`.
- **equalizer**: `get`, `set_enabled`, `set_band` (una barra: banda 0-9, valor -10..10),
  `set_bands` (las diez), `set_preset`.
- **video**: `get`, `set_scale` (auto, fit, zoom, fill, 16:9, 4:3), `set_brightness`, `set_orientation`.
- **library**: `search`, `stats`, `rescan`, `get_sort`, `sort` (también por `language`), `browse`, `favorites`, `lyrics`.
- **playlist**: `list`, `create`, `add_songs`, `songs`, `remove_songs`, `play` (con `shuffle=true` es el botón «Aleatorio»).
- **metadata**: `get` (canciones y vídeos, con letra), `update` (título, artista, álbum, género, idioma de la canción, portada desde
  `coverUrl`; en vídeos también descripción, fecha y palabras clave), `update_many` (muchos elementos con una sola
  aprobación; `changes` es un array JSON) y `set_lyrics` (texto o LRC; vacío borra). Todas piden aprobación en el teléfono.
- **appearance**: `get`, `set_theme`, `set_accent`, `set_look`, `reset_look`.
- **audio**: `get_levels`, `set_level` (techo de volumen y ganancia de cada modo), `reset_levels`.
- **settings**: `get`, `set_language`, `set_audio_mode`, `set_transitions`, `set_volume_leveling` («Igualar el volumen»),
  `set_hardware_acceleration`, `set_play_with_others`, `set_option`.
- **library / playlist (extra)**: `library_set_favorite`, `playlist_rename`, `playlist_delete`.
- **archivos ocultos** (Ajustes › Archivos ocultos): `library_hidden_list` (lo oculto, con `recording` para las grabaciones
  de voz y llamadas que Stone oculta solo), `library_hide` (`songIds`; el archivo sigue en el teléfono) y
  `library_show_hidden` (`songIds`; una grabación mostrada así no vuelve a ocultarse sola). Arka: «oculta esta canción»,
  «qué archivos ocultos tengo», «vuelve a mostrar la grabación 001».
- **1.9.0**: `library_set_scan_filter` (`minSeconds`, `minKb`; 0 apaga; lo oculto sale en `library_hidden_list`),
  `playlist_reorder` (`playlistId`, `songIds` en el orden nuevo; los que falten quedan detrás, nada se quita),
  `playlist_from_queue` (`name`: la cola actual, en su orden, como lista nueva), `player_shuffle_all` (toda la
  música en aleatorio, como el acceso «Mezclar todo» del icono), y la copia local: `backup_summary` (qué llevaría una
  copia ahora), `backup_export` (abre en el teléfono el diálogo «Guardar como»; nada se sube) y `backup_restore`
  (crítica: en «Lectura y escritura» se aprueba en el teléfono; luego la persona elige el archivo y Stone pregunta otra
  vez antes de reemplazar nada; las canciones de otro teléfono que no estén se saltan). Sin herramienta: el widget
  4×1 (vista del escritorio que pone la persona; sus botones ya son `player_*` y `player_set_favorite`), la vista
  previa al arrastrar la barra de un video (ayuda visual del dedo) e importar un `.lrc`/`.txt` (lo elige la persona
  en el selector de Android; Arka pone letras con `metadata_set_lyrics`). `video_set_scale` acepta también `16:9` y
  `4:3`. Arka: «oculta los audios de menos de 30 segundos», «pon esta canción primero en
  Rock», «guarda la cola como lista Viaje», «mezcla todo», «haz una copia de seguridad», «restaura mi copia».
- **2.0.0**: `library_formats` (lectura: cuántas canciones y videos hay de cada formato, quién los decodifica —`stone` o
  `android`— y `convertedOriginalsNotListed`, los originales que no se listan porque está su conversión) y
  `backup_import_lite` (crítica: abre en el teléfono el selector para elegir una copia guardada en Stone Lite; Stone
  enseña cuánto sumaría y pregunta; solo añade listas, favoritas, contadores, ocultas y letras). Cada canción de
  `library_search` y similares trae `format`. `stone_troubleshoot code=NOT_PLAYABLE` explica qué hacer con un formato
  que el teléfono no decodifica. Sin herramienta: «Abrir con Stone» (lo pide la persona desde otra app y solo
  reproduce) y saltar un archivo que no suena (lo hace el reproductor solo). «Deshacer el último cambio» del editor
  usa el mismo historial que `metadata_undo`. Arka: «¿qué formatos hay en mi música?», «trae mis listas de Stone Lite».
- **motor (Rust)**: `library_motor_status` (carpeta, calidad y progreso; `phase` puede ser `compressing`; `status` dice working, stalled, paused, failed, problems o empty, con `seen`, `unsupported` y `unreadable` para explicar una pasada vacía),
  `library_motor_convert` (convertir lo que falta en Cine y luego comprimir a la calidad elegida, en segundo plano), `library_motor_load` (cargar en la biblioteca lo ya convertido de la carpeta de destino; devuelve `songs`, `alreadyInLibrary` y `missingFiles`) y `library_motor_pause`. Elegir la carpeta de destino no tiene herramienta: lo hace la
  persona en Ajustes › Carpeta de destino.
- **metadata (lotes)**: `search_lyrics`, `fetch_lyrics`, `suggest_tags`, `suggest_tags_many`, `rename`,
  `prepare_write`, `history`, `undo`.
- **together** (2.2.0, «Escuchar juntos»): `status` (lectura: fase, teléfonos, qué suena, qué sigue y quién lo puso), `start`
  (`mode` = host o join; abre la hoja en el teléfono, con Stone delante), `leave`, `everyone_adds` (solo el anfitrión) y `sound`
  (`adjustMs` de −300 a 300 para un altavoz que suena tarde; `side` = both, left o right). Sin herramienta, a propósito: dejar
  entrar a alguien (la persona compara el código de las dos pantallas) y añadir una canción como invitado (se elige en la hoja).
- **stone**: `help`, `troubleshoot` (diccionario de soluciones), `activity` (tus últimas llamadas y errores),
  `job_status`, `job_resume`, `job_cancel` (trabajos en segundo plano; cada trabajo pertenece a quien lo inició y se
  detiene si se apaga la Conexión IPC).

El nombre MCP es `categoria_accion`, por ejemplo `equalizer_set_band`.

## Errores

| Respuesta | Significado | Qué hacer |
| --- | --- | --- |
| `IPC_OFF` | El interruptor de Stone está apagado | Encenderlo en Stone o en Arka. |
| `NOT_SAME_DEVELOPER` | Quien llama no es Arka con la misma firma | Solo Arka puede usar el canal. |
| `NO_SESSION`, `STALE`, `REPLAY`, `BAD_MAC` | Firma de la petición no válida | Arka abre otra sesión y repite una vez. |
| JSON-RPC `-32602` | Herramienta desconocida | `tools/list` o `stone_help`. |
| Resultado con `isError: true` | Parámetro inválido o acción rechazada | Leer el texto y corregir. |

## Permisos

Arka llama con **lectura y escritura**: puede usarlo todo y solo lo crítico (`playlist_delete`) pide aprobación en el
teléfono (hasta 60 s). Qué puede pedir cada IA lo decide Arka. Las ediciones de etiquetas, letras y portadas guardan
copia: `metadata_history` las lista y `metadata_undo` (por `backupId`, `batchId` o la última) las revierte.

Android exige su propio permiso para editar archivos de la biblioteca del teléfono. Stone lo pide
una sola vez por lote; con "Acceso a todos los archivos" (Seguridad) deja de pedirlo.

## Edición masiva

- `dryRun: true` en cualquier herramienta de edición devuelve qué cambiaría sin escribir nada.
- `metadata_update_many`, `metadata_set_lyrics_many`: array JSON en `changes`.
- `metadata_search_lyrics`: candidatos de lrclib.net para una canción, con `confidence` 0-1.
- `metadata_fetch_lyrics`: busca, empareja cada resultado con su canción y guarda por lote solo los
  que superan `minConfidence` (0.75). El resto vuelve como `LOW_CONFIDENCE` con candidatos; se
  guardan con `choices: [{"songId":"…","lrclibId":123}]`.
- `metadata_rename`: plantillas `{title} {artist} {album} {file} {date} {n} {n:2}`, `clean`
  (quita `_`, extensiones, `[1080p]`, `x264`, IDs de YouTube…) y `find`/`replace` con regex.
- Los lotes devuelven `total`, `updated`, `failed`, `durationMs`, `batchId` y un resultado por elemento.
- Las letras guardadas por API también se escriben dentro del archivo cuando es un `.mmpt2`, MP3, M4A, FLAC, OGG, Opus,
  AAC o WAV y Android ya lo permite: `embeddedInFile: true`. `metadata_undo` restaura también el archivo. Los
  cambios de un video se guardan en Stone.

### Lotes grandes, trabajos y límites de lrclib.net / iTunes

- Hasta 10 elementos responden directamente. Con más (o `background: true`) la herramienta devuelve
  al instante un `jobId`; el trabajo sigue en el teléfono, canción por canción.
- `stone_job_status jobId=…` (cada 10-20 s): `status` (`running`, `waiting`, `paused`, `done`,
  `cancelled`), `done/total`, `percent`, un resultado por canción (`since` para leer solo lo nuevo) y
  `remainingSongIds`. `stone_job_resume` continúa; `stone_job_cancel` detiene.
- Stone espacia las peticiones (lrclib.net ~0,7 s, iTunes 3 s) y las comparte entre agentes. Ante un
  HTTP 429 respeta `Retry-After`; si sigue, devuelve `RATE_LIMITED` con `retryAfterSeconds`. Un lote
  directo se detiene ahí y devuelve `remainingSongIds`; un trabajo espera (cada vez más) y sigue solo.

## Guardados seguros (1.9.1)

Toda escritura dentro de un archivo de la persona (etiquetas, letra, portada, deshacer) pasa por una copia de
seguridad comprobada y una escritura verificada. Si se rechaza o se devuelve el archivo, la herramienta falla con
`NOT_ENOUGH_SPACE` (no hay sitio para la copia; nada cambió), `SAVE_PENDING` (un guardado anterior de ese archivo se
cortó y aún no se pudo terminar; abrir Stone lo termina), `FILE_RESTORED` (falló a mitad y el archivo volvió a como
estaba), `FILE_PENDING_RECOVERY` (falló y no se pudo devolver todavía; Stone guarda la copia y lo devuelve al
arrancar) o `WRITE_FAILED` (otro fallo; el archivo no cambió). `metadata_history` y `metadata_undo` solo ven cambios
que se escribieron bien, y `metadata_undo` sin nada deshecho y con fallos responde con error.

## Códigos de error

`structuredContent.error.code` (y `[CODE]` al inicio del texto): `UNKNOWN_TOOL`, `INVALID_PARAM`,
`NOT_FOUND`, `READ_ONLY_TOKEN`, `USER_DENIED`, `ANDROID_CONSENT`,
`UNSUPPORTED_FORMAT`, `STONE_CLOSED`, `LYRICS_NOT_FOUND`, `LOW_CONFIDENCE`, `RATE_LIMITED`, `NETWORK`,
`SKIPPED`, `ACTION_FAILED`. Avisos: `TITLE_HAS_EXTRAS` (con `suggestedTitle`). Muchos incluyen `hint` y
`solution: "stone_troubleshoot code=…"` con cómo resolverlo.

## Seguridad

- **Cerraduras del canal, todas necesarias:** permiso de firma `com.zirakusa.gatewayhub.permission.LINK`; quien llama es
  el paquete oficial de Arka con la misma firma; el interruptor de Stone (apagado de fábrica); y, desde que Arka abre
  sesión (`handshake`, clave aleatoria de 32 bytes solo en memoria), cada `tool` lleva `nonce`, `at` y `mac`
  (HMAC-SHA256) y la respuesta vuelve firmada. Más de 60 s → `STALE`; nonce repetido → `REPLAY`.
- **Historial** (`access_log`, también en Ajustes): cuándo, quién, 200/401/403, «tools/call nombre» y ms. Nunca
  argumentos ni respuestas; las últimas 200, en el teléfono, fuera de copias. Arka lo muestra en **MCP › Puertos**.
- Cada llamada se ejecuta con su propia autorización (`AuthContext` en su corrutina); los trabajos en segundo plano son
  de quien los creó y se detienen si se apaga la conexión.
