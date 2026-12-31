# Stone Kotlin 2.2.1

- **Al borrar, burbujas:** la canción se deshace en burbujas que suben y estallan, y desaparece. Sustituye a las letras que volaban a la
  papelera. Dura poco más de un segundo y no bloquea la pantalla.
- Ahora se ve en **todas** las filas que borras a la vez, no solo en la primera, y también en los videos.
- La canción sale de la lista antes: en cuanto su fila se deshace, sin esperar a que terminen las burbujas.
- Si el teléfono tiene las animaciones apagadas, se borra sin burbujas. Lo borrado sigue yendo a «Eliminado recientemente».
- Sin herramienta MCP ni frase en Arka: es solo cómo se ve.

# Stone Kotlin 2.2.0

- **Escuchar juntos:** varios teléfonos cercanos oyen la misma canción a la vez, sin internet ni cuentas. Uno pone la música
  y hasta siete se unen; quien pone la música compara un código y deja entrar. Está en Herramientas rápidas y en las opciones
  del reproductor.
- **Cola entre todos:** los invitados añaden canciones de su propia biblioteca y se ve quién puso cada una. El anfitrión puede
  apagarlo.
- **Cada quien, a su manera:** pausar solo en tu teléfono, usarlo como lado izquierdo o derecho del estéreo y corregir a oído
  un altavoz Bluetooth que suena tarde.
- Las canciones se copian por un rato a los otros teléfonos y se borran al salir. Los videos no se comparten y, mientras dura,
  la velocidad queda en 1×.
- Pide permisos nuevos (Bluetooth, Wi‑Fi cercano o, hasta Android 12, ubicación) solo al usarlo. Necesita los Servicios de
  Google Play.
- Comprobado con teléfonos simulados en el ordenador; falta oírlo en teléfonos reales.
- MCP: `together_status`, `together_start`, `together_leave`, `together_everyone_adds` y `together_sound`.

# Stone Kotlin 2.1.0

- **Igualar el volumen** (Ajustes, junto a Crossfade; apagado de fábrica): todas las canciones suenan igual de fuerte. Stone
  mide cada una una sola vez, en el teléfono, y sube o baja la canción entera; no comprime nada ni cambia el archivo. La
  primera vez que suena una canción el volumen se ajusta suavemente a los pocos segundos; después entra ya igualada. Las
  muy fuertes sonarán más bajas: es lo que las iguala con las demás. Apagado, el sonido sale idéntico al de antes.
- **Etiquetas, portada y letra también en WAV, AAC y Opus.** Ahora las escribe el motor de Stone en Rust para todos los
  formatos; el audio se copia tal cual y lo que no editas se queda como estaba. En los videos siguen sin escribirse dentro.
- **Letras guardadas en un WAV:** ahora se leen.
- Fuera jaudiotagger, la única pieza con licencia LGPL.
- MCP: `settings_set_volume_leveling`; el dato, en `settings_get`. Arka: «iguala el volumen de mis canciones».

# Stone Kotlin 2.0.0

Stone y Stone Lite se unen: una sola app para toda tu música y tus videos.

- **Stone reproduce tus archivos tal como están:** además de `.mmpt2` y `.mmpt5`, ahora entran MP3, M4A, AAC, FLAC, OGG,
  Opus y WAV, y videos MP4, M4V, MKV, WebM, MOV y 3GP. Los decodifica Android con lo que trae tu teléfono y suenan por el
  motor de Stone: ecualizador, volumen, velocidad, transiciones, cola sin cortes, temporizador, notificación y widgets
  funcionan igual con todos.
- **Convertir es opcional.** El Convertidor sigue en Ajustes y ahora también acepta Opus, MKV y WebM.
- **Ningún códec ajeno dentro de la app:** el convertidor ya no lleva los lectores de MP3, AAC, Vorbis… que tenía; usa los
  de Android.
- **Sin duplicados:** si están el original y su `.mmpt2` o `.mmpt5`, se ve solo el convertido, que hereda una vez las
  favoritas, listas, contador y letra del original. Si no está claro que sean la misma canción, se ven los dos. Si borras el
  convertido, vuelve a verse el original. Ningún archivo se toca.
- **Lo que tu teléfono no puede leer se dice:** si falta el decodificador o el archivo está dañado, Stone lo explica y sigue
  con la siguiente canción.
- **Etiquetas, portada y letra** de MP3, M4A, FLAC y OGG: se editan dentro del archivo, sin tocar el audio, con la misma
  escritura segura de la 1.9.1. Stone pregunta antes y el editor tiene «Deshacer el último cambio». En WAV, AAC, Opus y
  videos no se escriben etiquetas dentro del archivo.
- **Traer de Stone Lite:** guarda una copia en Stone Lite (Ajustes › Copia de seguridad) y elígela en Stone, en Ajustes ›
  Copia de seguridad › «Traer de Stone Lite». Te enseña cuánto sumaría y solo añade: listas, favoritas, reproducciones,
  archivos ocultos y letras. Los ajustes y el ecualizador de Stone no cambian. Las canciones que Stone Lite leía de una
  carpeta elegida solo se reconocen si eliges esa misma carpeta en Stone.
- **«Abrir con Stone»** acepta cualquiera de esos formatos y solo reproduce. Con Stone cerrada también: antes, la orden se perdía y
  aparecía en pausa lo último que sonaba (igual con lo que pide Arka).
- **Los avisos salen en el idioma elegido en Stone** (reproductor, notificaciones, widgets, Convertidor y guardado de
  etiquetas); antes salían en el del teléfono.
- **Convertidor:** si el sonido del original falla a medias, no se guarda una copia muda o cortada: se dice.
- **Cola larga:** corregido un fallo que podía hacer que una cola larga dejara de encadenar canciones sin corte.
- **Copia de seguridad:** si no se pudo leer lo que tenía el archivo elegido y la escritura falla, el aviso lo dice.
- **Arka:** `library_formats` (qué formatos hay y cuántas de cada uno) y `backup_import_lite` (abre «Traer de Stone Lite»;
  se aprueba en el teléfono). Las canciones traen su `format`.
- **Al actualizar** se conservan biblioteca, listas, favoritas, contadores, ajustes y carpetas. La primera vez que abras
  Stone revisa tus carpetas para sumar los formatos nuevos.
- Misma firma que 1.9.1: actualiza sin desinstalar. Stone Lite es otra app y no se desinstala sola.
- **Límites:** qué formatos suenan depende del teléfono; el Convertidor acepta piezas de hasta unos 45 minutos; el motor trabaja a 16 bits; en un MP3 el salto a
  un punto puede caer unas centésimas de segundo después; en Android 8 a 10, editar un archivo que Stone encontró sin elegir su carpeta pide elegirla.
- **Probado en un Android 11 emulado** (sin pantalla visible): MP3, M4A, AAC, FLAC, OGG, Opus, WAV y el sonido de MP4, MKV y
  WebM se decodifican enteros y casi todos desde la primera muestra (AAC suelto y MKV, 23 milésimas después); los saltos;
  la conversión de canciones y videos y su vuelta; pasar de una canción a otra; saltar un archivo dañado, y «Abrir con
  Stone» con la app cerrada.
- **No probado en un teléfono real:** cómo se oye y se ve de verdad (salida de sonido, imagen, sincronía, cortes entre
  canciones), los permisos para editar y el selector de «Traer de Stone Lite».

# Stone Kotlin 1.9.1

Solo arreglos.

- **Guardar etiquetas ya no puede dejar una canción rota:** antes, cambiar título, artista, portada o letra de un
  `.mmpt2` reescribía el archivo encima; si se cortaba a medias (sin espacio, Stone cerrado por Android, permiso
  retirado) la canción quedaba dañada y sin copia. Ahora cada guardado (editor de etiquetas, letra dentro del archivo,
  portada, ediciones de Arka sueltas o por lotes y sus «deshacer») hace primero una copia de seguridad del archivo en
  el almacenamiento privado de Stone, comprobada, anota que el guardado está pendiente, escribe, vuelve a leer el
  archivo para comprobarlo y solo entonces borra la copia. Si algo falla, el archivo vuelve a como estaba al momento.
  Si ni siquiera se puede devolver (por ejemplo, se retiró la tarjeta), Stone lo dice, conserva la copia y lo
  devuelve al volver a arrancar. Si no hay espacio para la copia, no se toca nada y Stone lo dice.
- **Si Stone se cierra en mitad de un guardado,** lo primero que arranca después (la pantalla, el reproductor o la
  conexión con Arka) devuelve el archivo a como estaba, sin preguntar. Si Android quitó el permiso de escritura, el
  archivo se queda como está hasta abrir Stone, que pide el permiso de nuevo («Más tarde» lo vuelve a preguntar la
  próxima vez); mientras tanto ese archivo no se puede editar. Si la copia de seguridad de un guardado cortado ya
  no existe, Stone avisa de que ese archivo no se pudo recuperar y, al aceptarlo, deja editarlo de nuevo. Las copias
  temporales que quedaran en la caché y las copias de seguridad sin guardado pendiente se borran al arrancar, antes
  de cualquier edición.
- **Arka:** si un guardado se rechaza (`NOT_ENOUGH_SPACE`, `SAVE_PENDING`), se tuvo que devolver el archivo
  (`FILE_RESTORED`), espera a devolverse (`FILE_PENDING_RECOVERY`) o falla de otro modo (`WRITE_FAILED`),
  `metadata_update`, `metadata_set_lyrics`, sus versiones por lotes y `metadata_undo` responden con ese error y nunca
  como hecho: la letra ya no se queda «solo en Stone» cuando el archivo podía llevarla y falló. `metadata_undo` sin
  nada deshecho y con fallos es un error. El historial para deshacer solo anota un cambio después de escribirlo bien. Sin
  herramienta MCP nueva: es la misma escritura de siempre hecha de forma segura, y lo que hay que saber llega en los
  errores de las herramientas que ya existen.
- **Copia de seguridad:** «Guardar copia» arma la copia entera en memoria y comprueba que se lee completa antes de
  escribir en el archivo elegido. Si ese archivo ya tenía algo (una copia anterior), lo guarda aparte y, si la
  escritura falla, lo devuelve; el aviso dice si el archivo conserva lo que tenía o si no se pudo devolver. Un archivo
  de más de 20 MB no se reemplaza.
- **Convertidor:** al completar las etiquetas de un `.mmpt2` ya convertido, el archivo viejo se aparta antes de que el
  nuevo tome su nombre y se borra solo al final; antes, si el cambio de nombre fallaba, se perdían los dos.
- **Corrección de conteo en `playlist_list`:** el número de canciones de cada lista cuenta solo las que están en este
  teléfono (una copia restaurada de otro teléfono puede nombrar canciones que aquí no existen).
- La política de privacidad (es/en) menciona la copia editada temporal en la caché, la copia temporal de seguridad
  del archivo, el contenido anterior que se guarda un momento al reemplazar una copia y la copia que guardas tú.
- Misma firma de la familia que 1.9.0: actualiza sin desinstalar.
- **No probado en un teléfono real:** un guardado cortado de verdad (Stone cerrado a la fuerza o teléfono sin espacio
  a mitad de escritura), la recuperación al volver a abrir, los diálogos de permiso y de archivo no recuperable,
  guardar una copia encima de otra en un proveedor real y el cambio de nombre en una carpeta elegida. Solo hay pruebas
  unitarias y Robolectric (con fallos simulados en cada paso de la escritura) y lint.

# Stone Kotlin 1.9.0

- **Copia de seguridad local:** Ajustes › Copia de seguridad guarda en un archivo que eliges (Android te pregunta dónde)
  tus listas, favoritas, conteos de reproducción, recientes, letras escritas en Stone, archivos ocultos, el
  ecualizador y preferencias de reproducción, y los ajustes. La música no va dentro y nada se sube a internet.
  «Restaurar copia» te enseña cuántas listas, favoritas, conteos, letras y ajustes trae y solo reemplaza si dices
  «Restaurar»; después la pantalla se recarga. Las carpetas elegidas y las imágenes propias no viajan en la copia (son
  de esta instalación). Las canciones se guardan con su dirección en el teléfono (`content://`): en el mismo teléfono
  vuelven a encontrarse; en otro teléfono, las que no estén se saltan (no se muestran ni cuentan) sin dar error. Arka:
  «haz una copia de seguridad», «qué llevaría la copia», «restaura mi copia» (`backup_export`, `backup_summary`,
  `backup_restore`; restaurar pide aprobación en el teléfono).
- **Ocultar audios cortos o pequeños:** Ajustes › Escanear tiene «Duración mínima» (15, 30, 60 o 120 s) y «Tamaño
  mínimo» (100, 300 o 1000 KB). Se ocultan los audios que duran eso o menos, o que pesan menos de ese tamaño: tonos,
  sonidos y clips quedan fuera de la biblioteca, en Archivos ocultos, donde «Mostrar» devuelve uno. Los videos no se
  filtran y el archivo no se toca. Arka: «oculta los audios de 30 segundos o menos» (`library_set_scan_filter`).
- **Ordenar una lista a mano:** en una lista propia, con el orden «Agregado», cada canción tiene un asa para
  arrastrarla arriba o abajo; el orden se guarda. Arka: «pon esta canción primero en Rock» (`playlist_reorder`).
- **Guardar la cola como lista:** botón nuevo en la cola; pide un nombre y crea la lista con la cola en su orden.
  Arka: «guarda la cola como lista Viaje» (`playlist_from_queue`).
- **Mezclar todo:** mantén pulsado el icono de Stone y elige «Mezclar todo» para oír toda tu música en aleatorio.
  Arka: «mezcla todo» (`player_shuffle_all`).
- **Widget 4×1:** una barra de música de una fila (portada, título, anterior, reproducir, siguiente y favorito),
  además del widget 4×2. Sin herramienta MCP: es una vista del escritorio que pone la persona, y sus botones ya tienen
  herramientas (`player_play`, `player_pause`, `player_next`, `player_previous`, `player_set_favorite`).
- **Video, escala 16:9 y 4:3:** «Cambiar encuadre» suma 16:9 y 4:3 a Automático, Original, Llenar y Estirar: la imagen
  entera con la forma elegida, para videos guardados con la forma equivocada. Arka: «pon el video en 4:3»
  (`video_set_scale` con `16:9` o `4:3`).
- **Video, vista previa al buscar:** al arrastrar la barra de tiempo de un video aparece el fotograma de ese punto con
  su minuto. Sin herramienta MCP: es una ayuda visual del dedo sobre la barra. (El bloqueo de toques ya existía.)
- **Letras desde un archivo:** en el editor de letras, «Importar archivo .lrc o .txt» abre el selector de Android; la
  letra (sincronizada o no; UTF-8, UTF-16 o Latin-1) se abre en el editor para revisarla y guardarla en la canción como
  cualquier otra. Sin herramienta MCP nueva: elegir un archivo del teléfono lo hace la persona en el selector, y Arka
  ya puede poner una letra LRC con `metadata_set_lyrics`.
- **Ecualizador con preajustes propios:** los 15 preajustes (Graves, Voz, Agudos, Pop, Rock, Jazz…) tienen valores
  nuevos diseñados para el motor de Stone: curvas suaves, sin saltos y sin forzar 31 Hz. Explicados uno por uno en
  `docs/ECUALIZADOR.md`. Si ya tenías uno elegido, tus barras guardadas no cambian hasta que toques otro preajuste;
  con «Según el género» encendido, cada canción sigue recibiendo el preajuste de su género (ya con los valores nuevos).
- Misma firma de la familia que 1.8.38: actualiza sin desinstalar.
- **No probado en un teléfono real:** el widget 4×1, la vista previa al buscar en video, la escala 16:9/4:3, arrastrar
  canciones en una lista, los diálogos de guardar y abrir (copia y letras), el filtro de audios cortos en una
  biblioteca real y cómo suenan los preajustes nuevos. Solo hay pruebas unitarias, Robolectric y lint.

# Stone Kotlin 1.8.38

- **Grabaciones ocultas:** las grabaciones de voz y de llamadas (carpetas como Recordings, Call, Grabaciones o notas de
  voz de WhatsApp, nombres como «Grabación 001» o «PTT-…-WA…», y lo que Android 12+ marca como grabación) ya no aparecen
  en la biblioteca. El archivo sigue en el teléfono.
- **Ocultar:** el menú de la canción tiene «Ocultar», encima de «Borrar», para lo que el filtro no detecte.
- **Ajustes › Archivos ocultos:** lista lo oculto (con su número) y «Mostrar» lo devuelve a la biblioteca; una grabación
  que muestras no se vuelve a ocultar sola.
- **Arka:** herramientas `library_hidden_list`, `library_hide` y `library_show_hidden` («oculta esta canción», «qué
  archivos ocultos tengo», «vuelve a mostrar la grabación 001»).
- Misma firma de la familia que 1.8.37: actualiza sin desinstalar.

# Stone Kotlin 1.8.37

- **Color vainilla:** nuevo color de acento en Personalización (el crema de la paleta de Stone), junto a dorado y
  personalizado.
- Misma firma de la familia que 1.8.36: si ya tienes 1.8.36 instalada, actualiza sin desinstalar.

# Stone Kotlin 1.8.36

- **Escanear solo una vez:** nuevo interruptor en Ajustes › Escanear. Con «Escanear automáticamente», la biblioteca se
  busca solo la primera vez que abres Stone en cada inicio de la app.
- **Tipos de letra:** la letra elegida se aplica a todos los textos de la app.
- **Vídeos:** la conversión a `.mmpt5` sigue fallando en algunos vídeos; pendiente de diagnóstico.
- **Aviso de instalación:** la firma cambió. Hay que desinstalar Stone 1.8.35 e instalar esta versión; los datos locales
  de la app se pierden salvo copia previa.

# Stone Kotlin 1.8.35

- **Borrar sin bloquear la lista:** la animación ya no tapa la pantalla. Las letras salen del título de la canción que
  borras, vuelan a la papelera y la fila se oculta mientras vuela.
- **Las letras siguen a la canción:** si mueves la lista mientras caen, las letras van con la fila y no se quedan en el
  sitio viejo.

# Stone Kotlin 1.8.34

- **Borrar sin bloquear la pantalla:** la animación de letras y portada ya no es un diálogo. Sale sobre la app,
  no oscurece nada y no impide tocar la lista: puedes seguir navegando mientras las letras caen a la papelera. Si borras
  varias seguidas, cada animación termina su borrado.

# Stone Kotlin 1.8.33

- **Menos RAM y código más limpio:** el fondo de pantalla se guarda en 16 bits (la mitad de memoria) y la portada del
  editor de etiquetas se decodifica reducida; la caché de portadas se libera al salir de Stone. Se arreglan los avisos
  del compilador (`!!` sobrantes, condiciones siempre verdaderas, iconos deprecados).
- **Borrar con animación, sin diálogo:** «Borrar» en canciones o videos ya no pide confirmación. Las letras de la
  canción salen una a una, vuelan hasta la papelera y al final cae la portada. La canción pasa a «Eliminado
  recientemente», desde donde se puede restaurar; el archivo solo se borra con «Eliminar para siempre», que sigue
  pidiendo confirmación.
- **Fuera de Stone, casi nada en memoria:** al salir se liberan la lista de canciones, la imagen de fondo y la caché de
  portadas; solo siguen activos la reproducción y los controles. Al volver se leen otra vez del índice guardado.

# Stone Kotlin 1.8.32

- **Idiomas:** Stone ahora está en 61 idiomas, con las cadenas nuevas traducidas en cada uno.
- **Reproductor, aviones en anterior y siguiente:** el avión vuela en arco sobre Play y aterriza en su botón, y la canción cambia al instante.
- **Lint:** sin avisos nuevos en las traducciones.
- **Biblioteca vacía con salida:** dice qué va ahí y trae el botón «Elegir carpeta con música» (o «con videos»); una
  búsqueda sin resultados explica cómo ampliarla.
- **Silueta de carga:** al abrir Stone y mientras actualiza la biblioteca, la lista (y los videos) muestran la forma de
  lo que viene en vez de «No hay canciones»; también al buscar letras o etiquetas en internet.
- **«Reintentar»** junto al aviso «No se pudo actualizar la biblioteca», en la búsqueda automática de letras y de
  etiquetas, y en el buscador web de letras (con «Volver»), cuando la página no carga.
- **Aviso «Sin conexión»** arriba de lo que usa internet: búsqueda automática de letras (lrclib.net), «Completar
  etiquetas» (iTunes) y el buscador web de letras.
- **Errores bajo el campo:** nombre de playlist vacío (crear, renombrar y «Nueva playlist»), fecha de video que no
  existe o sin formato AAAA / AAAA-MM / AAAA-MM-DD (y no deja guardar) y color Hex inválido en Personalizado.
- Si la portada elegida en «Completar etiquetas» no se puede descargar, el editor lo dice en vez de callar.
- Las playlists automáticas vacías (favoritas, recientes, más reproducidas, con letras) dicen cómo se llenan; «Agregar
  canciones» avisa cuando ya no quedan canciones por agregar.

# Stone Kotlin 1.8.30

- **MCP: idioma.** `metadata_get` devuelve el idioma de la canción y `metadata_update` lo edita (`language`: spa, eng,
  Español…; vacío lo quita). `library_sort` acepta `by=language`.
- **MCP: `playlist_play` con `shuffle`** para reproducir una lista en orden aleatorio.
- Arka entiende «ordena por idioma», «cambia el idioma de esta canción a spa» y «pon la lista X en aleatorio».

# Stone Kotlin 1.8.29

- **Crear una playlist, como en la referencia.** «Nueva playlist» abre una pantalla «Editar» con la portada (puedes
  elegir una de tu galería), «Cambiar imagen» y el nombre con su contador. Al guardar aparece la lista de canciones con
  «Seleccionar todos», buscar y «Agregar»; si das atrás, la playlist se crea vacía.
- **Dentro de una playlist:** portada grande (tócala para cambiarla desde la galería), nombre con lápiz para renombrar,
  botones **Reproducir** y **Aleatorio**, la lista de canciones y «Agregar canciones» al final.
- **Arriba a la derecha:** botón de **ordenar** (orden de agregado, título, artista, álbum, duración) y los tres puntos
  con **Agregar canciones**, **Administrar** (marcas varias canciones y las quitas de la lista) y **Eliminar lista de
  reproducción** (pide confirmar; las canciones se quedan en la biblioteca).
- Las playlists automáticas (favoritas, recientes, más reproducidas, con letras) no cambian.

# Stone Kotlin 1.8.28

- **Ordenar por Idioma.** Vuelve la opción en «Ordenar por»: primero las canciones sin idioma, luego cada idioma (el que
  tiene más canciones va primero) y al final las etiquetas que Stone no reconoce. «Descendente» invierte el orden.
  Entiende códigos y nombres (spa, es, Español, eng, English…).
- **Editor de metadatos: campo «Idioma».** Se guarda dentro del `.mmpt2` (etiqueta LANGUAGE) sin tocar el audio; si lo
  dejas vacío, se quita. La biblioteca lo lee al escanear, así que lo que escribas se ve al guardar.
- Las canciones ya convertidas no traen idioma: asígnalo desde el editor. (Por MCP todavía no se puede editar el idioma.)

# Stone Kotlin 1.8.27

- **El gesto de Android ya te saca de Ajustes.** Si entrabas a un ajuste y volvías al menú, el gesto atrás no cerraba
  Ajustes; ahora vuelve un paso dentro de un ajuste y cierra Ajustes desde el menú.
- **Colores más simples** (Temas y personalización): el acento, el color de las letras y el de los iconos ofrecen
  «Por defecto» (el color de la app) y «Paleta». Tocar «Paleta» abre la paleta y el campo de código; tocar su nombre de
  nuevo la esconde. El color elegido en la paleta se guarda para las letras y para los iconos.
- **Buscador de Ajustes más suave:** bordes totalmente redondeados y un borde discreto que solo se ilumina al escribir.
- **Barra de selección:** «Compartir» ahora es una carta cuya solapa se abre al tocarla (y una vez al aparecer la barra);
  el tacho es el mismo de siempre, pero se inclina al tocarlo.

# Stone Kotlin 1.8.26

- **La velocidad de reproducción ahora funciona.** Antes se guardaba pero nunca llegaba al motor, así que 1,25× no
  cambiaba nada. Ahora el audio se estira sin cambiar el tono (WSOLA) y la posición y el reloj del video cuentan lo que
  suena de verdad. A 1× todo suena igual que siempre.
- **Temas suaves:** los temas beige y taupe pierden el azul y el acento pasa a un dorado apagado.
- **Cambiar el tamaño de letra ya no te devuelve a Apariencia.**
- Queda pendiente «Ordenar por idioma»: leía etiquetas de MP3 y FLAC, y la biblioteca ya es solo `.mmpt2`/`.mmpt5`.

# Stone Kotlin 1.8.25

- **Convertir a `.mmpt2` va más rápido en segundo plano.**
  - Antes, por cada canción, Stone volvía a preguntar a Android por todos los archivos de la carpeta de destino: con
    cientos de canciones, cada una tardaba más que la anterior. Ahora cada carpeta se lee una sola vez.
  - En teléfonos con 4 núcleos o más y memoria libre de sobra, se convierten **dos canciones a la vez**: mientras una
    se codifica, la otra se lee y se decodifica. Los videos siguen de uno en uno.
- **Nuevo: Ajustes › Convertidor › «Convertir sin prisa»** (apagado de fábrica): una canción a la vez, con prioridad
  baja y una pausa entre canciones. El teléfono va más fresco y el resto de apps más fluidas; tarda más. Se puede
  encender o apagar a mitad de una conversión y vale desde la siguiente canción.
- **Barras de carga nuevas:** al abrir Stone (mientras busca música y revisa las `.mmpt2`) y al convertir, una barra de
  segmentos que se van fijando, con un pulso por delante. Al convertir, los segmentos fijos siguen el avance real;
  al abrir, se llena despacio sin pasar del 90 % hasta que termina.
- **Favorito con estallido:** el corazón del reproductor rebota al marcarlo y suelta corazoncitos.
- Sin herramienta MCP nueva: la conversión no tiene herramienta (una IA no lanza trabajos de horas en el teléfono) y
  la barra y el corazón son solo dibujo. Favorito ya tenía la suya.

# Stone Kotlin 1.8.24

- **Arreglo: tras 1.8.23 las canciones convertidas (`.mmpt2`) no aparecían al cerrar y volver a abrir.** Su lista solo
  se guardaba al terminar el escaneo completo, y ese escaneo se corta al salir de Stone. Ahora la carpeta del
  convertidor se revisa aparte, nada más abrir: no espera al escaneo completo, no se corta al salir, va mostrando las
  canciones mientras las encuentra y guarda el avance cada 20 canciones nuevas. Al volver a abrir salen al instante.
- Si la carpeta del convertidor no se puede leer, se conserva la lista anterior en vez de quedar vacía.
- Sin herramienta MCP: cambia cuándo aparecen las canciones, no qué se puede hacer.
- Pruebas: 191 en `:core` y `:app` y las del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.23

- **Las canciones salen al instante al abrir Stone.** Antes tardaban unos 30 segundos: al abrir, Stone recorría la
  carpeta del convertidor y abría cada `.mmpt2` para leer su ficha, y no mostraba nada hasta terminar. Ahora muestra
  enseguida lo último que sabía (el índice guardado) y revisa la carpeta después, sin bloquear la lista.
- **Revisar la carpeta también es más rápido:** cada carpeta se lee con una sola consulta, y una canción que no cambió
  (mismo tamaño y fecha) ya no se vuelve a abrir.
- La primera vez tras actualizar, las `.mmpt2` aparecen cuando termina esa primera revisión; desde entonces, al instante.
- El índice guarda también el género de cada canción.
- Sin herramienta MCP: cambia cuánto tarda, no qué se puede hacer.
- Pruebas: 188 en `:core` y `:app` y las del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.22

- **Nueva selección en la lista.** Al seleccionar canciones en la vista de lista, la esquina de la carátula se curva
  alrededor del check, con un borde fino, y la fila marcada se vuelve tarjeta. Ya no hay un círculo suelto a la
  izquierda de cada fila. El check va a la medida de la carátula (16 dp en la normal, 14 dp en la compacta), así que
  el hueco ocupa más o menos la mitad, como en el diseño. La lista de videos hace lo mismo con su miniatura.
- Sin herramienta MCP: es solo dibujo.
- Pruebas: 186 en `:core` y `:app` y 43 del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.21

- **El convertidor es mucho más rápido.** Convertir 198 canciones tardaba un día entero. Había dos causas:
  - Android congelaba Stone en cuanto salías de la app o se apagaba la pantalla, y la conversión solo avanzaba con
    Stone abierta. Ahora corre en primer plano, con su notificación «Convirtiendo 3 de 12: canción» y el botón
    «Detener», y sigue con la pantalla apagada. Al terminar deja el resumen en otra notificación.
  - El códec GSBI usa todos los núcleos del teléfono y calcula mucho menos para lo mismo. En una canción de 3,5
    minutos, codificar pasa de 7,7 s a 1,0 s en un procesador de 4 núcleos. El formato no cambia, sigue siendo sin
    pérdida y Stone lee igual los `.mmpt2` de antes; los nuevos pueden salir un 0,5–2 % más grandes.
- Sin herramienta MCP para convertir (igual que en la 1.8.20): lo decide la persona en el teléfono.
- Pruebas: 184 en `:core` y `:app`, 43 del motor de Stone y 77 del códec (`mmpt-core`) sin fallos; lint sin errores.

# Stone Kotlin 1.8.20

- **Se acabó el aviso rojo «No se pudo leer la carpeta».** No era la carpeta. Tras escanear, Stone guarda una copia de
  la biblioteca para Arka en `Descargas/model/gosbi/stone`. Si Android no dejaba escribirla, el escaneo entero se daba
  por fallido: salía el aviso y había que volver a elegir la carpeta cada vez. Ahora esa copia es opcional y la
  biblioteca se actualiza igual. Si algún día falla el escaneo de verdad, el aviso ya no pide elegir la carpeta otra vez.
- **Aviso de música nueva.** Al abrir Stone, el convertidor mira su carpeta de origen (Ajustes › Convertidor). Si
  encuentra música o videos sin convertir que no había avisado antes, sale una notificación: «N canciones nuevas sin
  convertir», con sus nombres y el botón «Convertir». Ese botón convierte solo esos archivos, no toda la carpeta.
  Nada se convierte sin ese toque. Al terminar, las canciones nuevas entran solas en la biblioteca.
- El escaneo sigue leyendo solo `.mmpt2` y `.mmpt5`. Se corrigió el texto de «Escanear todo el dispositivo», que aún
  hablaba de «música y vídeos» en general.
- Sin herramienta MCP para convertir: escribe archivos y gasta batería, así que lo decide la persona en el teléfono.
- Pruebas: 183 en `:core` y `:app` y 43 del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.19

- **Nuevo check de selección.** Al marcar una canción o un video en la cuadrícula, la esquina de la tarjeta se curva
  hacia dentro alrededor del check y el borde amarillo sigue esa curva. Ya no hay un arco suelto alrededor del círculo.
  Sin marcar, la tarjeta tiene sus cuatro esquinas redondas y el círculo vacío en el mismo sitio. Las miniaturas
  pequeñas de la vista de lista conservan las esquinas redondas, porque el hueco no cabe.
- Sin herramienta MCP: es solo dibujo.
- Pruebas: 179 en `:core` y `:app` y 43 del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.18

- **Stone usa solo su propio motor.** Reproduce únicamente `.mmpt2` (audio) y `.mmpt5` (video), con el motor de Stone.
  Ya no abre MP3, M4A, FLAC ni MP4 para sonar, ni usa los decodificadores del teléfono para reproducir. Un archivo de
  otro formato muestra «conviértelo primero».
- **Videos `.mmpt5` con el códec de video propio.** Ajustes › Convertidor convierte los videos MP4, MOV, M4V y 3GP a
  `.mmpt5`: la imagen se codifica con el códec propio de Stone (GSBV) y el sonido como en `.mmpt2`. La barra avanza
  dentro de cada video (tarda unos minutos por video) y «Detener» corta el que está en curso. Un MP4 sin imagen sale
  como `.mmpt2`. Los MP4 que antes salieron solo como `.mmpt2` reciben ahora también su `.mmpt5`.
- **El motor pinta los videos `.mmpt5`** al compás del sonido, y saca de ellos las miniaturas de la cola y de la barra
  de avance. La biblioteca lee del `.mmpt5` su título, duración y portada.
- **Editar etiquetas, portada y letra solo en `.mmpt2`.** Las escribe el motor dentro del `.mmpt2` sin tocar el audio.
  Los cambios de un video `.mmpt5` se guardan en Stone. Stone ya no escribe etiquetas en MP3, FLAC ni M4A.
- **Tono de llamada desde un `.mmpt2`:** el motor saca los 30 s elegidos en WAV, que es lo que Android sabe sonar.
- **El convertidor es lo único que lee otros formatos** (MP3, M4A, AAC, FLAC, OGG, WAV y videos MP4). Para convertir
  video usa una vez el decodificador del teléfono; para reproducir, nunca.
- Sin herramienta MCP nueva: editar fichas ya sale por `metadata_update` y `metadata_set_lyrics` (sus descripciones
  dicen ahora que el archivo solo se escribe en `.mmpt2`). Convertir videos no tiene herramienta: es un trabajo largo
  que la persona empieza en el teléfono, con carpetas que elige en el selector de Android.
- Sin verificar en un teléfono real: la conversión de video (decodificador del teléfono), la imagen del video en
  pantalla y el tono de llamada.
- Pruebas: 176 en `:core` y `:app` y 43 del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.17

- **Portada, letra y etiquetas dentro del `.mmpt2`.** Al convertir un MP3, M4A, OGG o FLAC, el convertidor guarda su
  portada, su letra (con o sin tiempos) y su título, artista, álbum, año y género. La biblioteca y el reproductor las
  muestran.
- **Las canciones ya convertidas se completan solas.** Al pulsar «Convertir» otra vez en Ajustes › Convertidor, las
  que ya estaban convertidas reciben la portada y las etiquetas de su original sin volver a convertir el audio
  (mucho más rápido). El mensaje final dice cuántas se completaron.
- **Títulos más limpios.** Si el original no trae título, los guiones bajos del nombre pasan a espacios
  («Let s raise a glass or two (MP3 320K)»).
- **«No se pudo leer la carpeta» ya no bloquea la biblioteca.** Una carpeta sin permiso se salta y se nombra; tocando
  el aviso la eliges de nuevo. El resto de la biblioteca se actualiza igual.
- **Fuera los MP3 que quedaban de versiones anteriores.** La lista guardada y el escaneo del teléfono solo muestran
  `.mmpt2` y `.mmpt5`.
- **ANC tiene su propio botón** en la cabecera (y en la barra lateral en horizontal); ya no está en Herramientas
  rápidas. Sigue avisando de que llegará con audífonos cableados.
- Sin herramienta MCP nueva: la ficha (título, artista, álbum, género) ya sale por las herramientas de biblioteca; la
  portada y la letra no salen del teléfono.
- Pruebas: 183 en `:core` y `:app` y 49 del motor Rust sin fallos; lint sin errores.

# Stone Kotlin 1.8.16

- **La biblioteca solo muestra `.mmpt2` (audio) y `.mmpt5` (video).** Cualquier otro archivo de la carpeta se ignora:
  Stone ya no busca ni lee MP3, M4A, FLAC u otros formatos en la biblioteca.
- **`.mpt4` retirado.** Ya no aparece ni se reproduce; es el formato antiguo.
- **El convertidor sigue en Ajustes › Convertidor.** Es el único lugar que lee MP3, M4A/MP4 de audio, AAC, FLAC, OGG y
  WAV para convertirlos a `.mmpt2`. Se quitó el canal antiguo de conversión que había dentro de la biblioteca.
- Pruebas: 179 en `:core` y `:app` sin fallos; lint sin errores.

# Stone Kotlin 1.8.15

- **Reproduce los `.mmpt2`.** Las canciones convertidas aparecen en la biblioteca desde la carpeta de destino del
  convertidor, con su título, artista, álbum y duración, y suenan desde su propio archivo. Stone lee solo lo que
  necesita, así que una canción larga no ocupa la memoria de su versión sin comprimir.
- **Ajustes › Convertidor.** Eliges la carpeta de origen y la de destino, y conviertes MP3, M4A/MP4 (audio), AAC,
  FLAC, OGG y WAV a `.mmpt2` sin recomprimir. Ves una línea de progreso y puedes detenerlo. Los originales no se tocan;
  lo que ya está convertido se salta al volver a empezar.
- **Ya no hay que elegir carpeta ni calidad al abrir la app.** Se quitó el paso obligatorio del motor y la conversión
  automática al arrancar.
- **Limitaciones de esta versión:** el convertidor corre mientras Stone está abierto (si Android cierra la app, hay que
  volver a iniciarlo), y los `.mmpt2` todavía no llevan carátula.

# Stone Kotlin 1.8.14

- **Nuevo modo Deportes.** Pensado para moverse: sonido bueno y reproducción estable. Está junto a Cine, Balanceado y
  Dormilón en las herramientas rápidas y en Ajustes › Modo de audio.
- **ANC aparece como «pronto».** El botón de cancelación de ruido ya está en las herramientas rápidas, pero todavía no
  hace nada: al tocarlo, Stone avisa de que no está activa. Hará falta auriculares con cable y micrófono.
- **Menos consultas al motor, menos batería.** Stone pregunta al motor con la frecuencia que pide cada modo (Cine cada
  150 ms, Balanceado 500 ms, Ahorro 2 s, Dormilón 3 s; en pausa, 3 s). Antes era fijo cada 150 ms.
- **Motor:** nuevo cancelador de ruido adaptativo en Rust (FxLMS), probado en simulación y todavía no conectado a la app.
  No se nota en el uso diario.

# Stone Kotlin 1.8.13

- **Arreglado: la música se cortaba y volvía a arrancar varias veces.** La versión 1.8.12 reabría la salida de sonido
  en cada consulta mientras sonaba. Ahora solo se reabre si se perdió de verdad; si no se puede, la música se pausa
  y le das a reproducir para volver a intentarlo.

# Stone Kotlin 1.8.12

- **Arreglado: el motor se detenía sin avisar.** Si la salida de sonido se cortaba (por ejemplo, al desconectar
  Bluetooth), Stone seguía marcando la canción como «sonando» pero en silencio. Ahora reabre la salida y, si no puede,
  pasa a pausa y lo muestra, para que puedas volver a darle a reproducir.

# Stone Kotlin 1.8.11

- **Recompilada con el código de Gosbi más reciente de Stone** (carpeta de destino y motor). No hay cambios visibles
  respecto a 1.8.10: instala encima de la anterior sin perder datos.

# Stone Kotlin 1.8.10

- **Las canciones borradas ya no vuelven.** Al vaciar la papelera, la copia convertida (`.mpt4`) de la carpeta de
  destino volvía a entrar en la biblioteca como si fuera otra canción. Ahora borrar una canción también esconde su
  copia, y «Eliminar para siempre» borra el `.mpt4` de la carpeta de destino.
- **El aviso rojo dice qué pasó y se puede cerrar.** En vez de «No se pudo reproducir esta canción…», muestra el motivo
  real (por ejemplo, qué archivo no se pudo abrir) y tiene una ✕ para quitarlo.
- **Una canción rota ya no para la música:** si está sonando y la siguiente no se puede abrir (borrada, sin permiso),
  Stone pasa a la que sigue. Solo se detiene y avisa si ninguna se puede abrir.
- Borrar una canción desde la biblioteca también la quita de la cola de reproducción.

# Stone Kotlin 1.8.9

- **Nuevo: «Cargar música de la carpeta»** en Ajustes › Carpeta de destino. Pone en tu biblioteca las canciones ya
  convertidas (`.mpt4`) con su título, artista, álbum, duración y portada, y suenan con el motor de Stone, aunque el
  archivo original ya no esté (otro teléfono, tarjeta retirada o borrado). Las que tienen su original en la
  biblioteca no se repiten: esas ya suenan desde su `.mpt4`. Dice cuántas cargó; si la carpeta aún no tiene nada
  convertido, lo dice.
- Una vez cargada, cada conversión que termina añade lo nuevo sola.
- MCP: `library_motor_load` hace lo mismo que el botón.

# Stone Kotlin 1.8.8

- **Media3 ya no está en Stone.** Todo suena con el motor propio en Rust: música y videos. Se quitaron ExoPlayer,
  la sesión de Media3 y su vista de video; el APK pesa ~1,3 MB menos.
- Los controles del sistema (notificación, pantalla de bloqueo, auriculares y Bluetooth, coche, Ajustes rápidos)
  ahora usan la sesión multimedia de Android directamente, con anterior, reproducir/pausar y siguiente.
- El video se pinta en una vista propia que respeta «Ajustar», «Recortar» y «Estirar».
- El crossfade vuelve a funcionar con el motor (baja y sube el volumen entre canciones).
- Si algo no se puede reproducir, Stone dice por qué (por ejemplo, «el motor aún no lee este formato de video»), y
  al tocar «Reproducir» otra vez lo vuelve a intentar.
- **Ya no disponible hasta que el motor lo tenga:** videos MKV, WebM y AVI (MP4, MOV, M4V y 3GP sí), subtítulos y
  elegir pista de audio. La velocidad de reproducción se guarda pero aún no se aplica.

# Stone Kotlin 1.8.7

- **Arreglado: «Empezar» no hacía nada y la conversión nunca arrancaba.** El botón ahora pone en marcha la conversión
  al instante (se ve «Preparando…» con su barra), sin depender de una comprobación guardada. Antes, si una sola
  canción traía un tamaño o una fecha desconocidos, el motor descartaba la lista entera, terminaba «sin nada» en
  silencio y además se quedaba anotado como hecho, así que no volvía a intentarlo. Ahora esa canción se convierte
  igual, una pasada vacía nunca se anota como hecha, y una canción cuyo nombre Android no da ya no se pierde.
- **Si no hay nada que convertir, lo dice y por qué:** no hay canciones en la biblioteca, «N archivos con un formato
  que el motor aún no lee» (con ejemplos) o que no se pudo abrir ninguna (permiso de música).
- Si Android no deja mostrar la notificación de la conversión, se convierte igual mientras Stone está abierta; si no
  deja ni empezar, aparece «La conversión se detuvo» con el motivo en vez de nada.
- MCP: `library_motor_status` añade `seen`, `unsupported`, `unreadable` y el estado `empty`.

# Stone Kotlin 1.8.6

- **Video en el motor de Stone (fase 3).** Los videos MP4, MOV y 3GP ya los lee el motor en Rust y los decodifica el
  hardware del teléfono, pintando directo en pantalla, con la imagen sincronizada con lo que se oye (también con
  auriculares Bluetooth, midiendo su retraso). Los videos girados del móvil se ven derechos. MKV, WebM y AVI, o un
  MP4 que el motor no pueda abrir, siguen con el reproductor anterior sin cortar.
- **Arreglado:** las canciones M4A con el índice al final del archivo no se podían leer ni convertir con el motor.
- **La conversión siempre a la vista.** Fuera de la pantalla de carga aparece arriba una tarjeta con barra de progreso:
  «Convirtiendo 12 de 340 · 3 %» y la canción de ahora, con un icono que gira solo mientras de verdad avanza. Si no
  avanza en 90 s lo dice («Sin avance desde hace…»), y también si está en pausa («Continuar») o si se detuvo, con el
  motivo («Reintentar»). Al terminar con fallos: «Con problemas: N» y la lista de canciones con su motivo en Ajustes ›
  Carpeta de destino. Si se detiene con Stone cerrado, queda una notificación con el motivo.
- MCP: `library_motor_status` añade `status` (working, stalled, paused, failed, problems), `error` y `problems`.

# Stone Kotlin 1.8.5

- **Arreglado: Stone se cerraba al pulsar «Empezar» tras elegir la carpeta de destino, y luego no dejaba entrar.**
  Un archivo de música dañado o un error al leer la carpeta cerraban toda la app, y al abrirla la conversión volvía a
  empezar por la misma canción. Ahora el motor atrapa esos fallos (la canción cuenta como «con problemas» y sigue
  sonando desde el original), la carpeta se lee dentro de la protección, y si Stone se cerrara igualmente en mitad de
  una canción, esa se salta la próxima vez en vez de cerrarse otra vez.
- **La música ya suena con el motor de Stone en Rust (fase 2).** Sale directo por AAudio, sin Media3: lee la versión
  convertida (`.mpt4`) y, si aún no está, el archivo original. Pasa a la siguiente canción sin silencio cuando tienen
  el mismo formato. El ecualizador y el refuerzo de volumen funcionan dentro del motor. Se pausa al quitar los
  auriculares o con una llamada, y baja el volumen con los avisos. Los videos siguen con el reproductor anterior.
- **Siempre la máxima calidad primero.** Cada canción se guarda la primera vez en Cine (sin pérdida, igual que el
  original). Si elegiste Equilibrada o Eco, después el motor la comprime («Comprimiendo X de Y»). Bajar la calidad en
  Ajustes › Carpeta de destino comprime también lo ya convertido.
- Aún no en el motor: velocidad de reproducción y crossfade (con la música en el motor no se aplican por ahora).

# Stone Kotlin 1.8.4

- **Motor de Stone en Rust (fase 1 de 4, `docs/MOTOR-RUST.md`).** Nuevo núcleo `android-native/motor/` sin recolector
  de basura: lee MP3, AAC/M4A, FLAC, OGG y WAV y los convierte al formato del motor (`.mpt4`, códec MPT4.5) con sus
  etiquetas y portada.
- **Carpeta de destino:** tras la bienvenida, Stone pide dónde guardar tu música convertida y en qué calidad (Cine sin
  pérdida, Equilibrada o Eco), con lo que ocupará. Luego, una pantalla de carga con un disco que gira, barras que bailan
  y frases graciosas; «Seguir usando Stone» la oculta y la conversión sigue con una notificación (Pausar).
  Tus archivos originales nunca se tocan. Las canciones nuevas se convierten solas al abrir Stone.
- **Ajustes › Biblioteca › Carpeta de destino**, entre «Escanear todo el dispositivo» y «Eliminado recientemente»:
  cambiar carpeta o calidad, ver el progreso y «Convertir lo que falta».
- MCP: `library_motor_status`, `library_motor_convert` y `library_motor_pause`.
- Todavía reproduce Media3; se va en las fases 2 (audio) y 3 (video).
- El APK pasa de 4,1 MB a 10 MB: lleva el motor para los tres tipos de procesador (arm64, arm de 32 bits y x86_64).

# Stone Kotlin 1.8.3

- «Pon New Americana» en Arka vuelve a funcionar: Stone tiene ahora la herramienta `player_play_by_title`, que busca la
  canción por su título (sin importar tildes ni mayúsculas, canciones antes que videos), ajusta volumen y ecualizador si
  se piden, y la reproduce. Si hay varias con el mismo título, Arka te pide elegir. Antes Arka llamaba a una herramienta
  que Stone no tenía y respondía «Actualiza Stone».
- **Gosbi:** Stone ahora escribe su biblioteca de música en `Descargas/model/gosbi/stone/library.json`
  (título, artista, álbum, carpeta, duración, género, si tiene letra, si es vídeo) después de cada
  escaneo. Arka puede leer ese archivo sin abrir Stone.
- Stone también escucha `command.json` en esa carpeta mientras la app está abierta: acepta órdenes
  de reproducción por id de canción o por texto de búsqueda (`play`), pausa/reanuda (`toggle`),
  siguiente y anterior. Cada orden ejecutada queda anotada en `command.done.json` para evitar
  repetirla.

# Stone Kotlin 1.8.2

- Se quita del APK la biblioteca OkHttp, que solo servía al relay (ya no existe): menos código y nada que pueda
  conectar con Cloudflare. Stone sigue hablando solo con Arka, por IPC firmado.

# Stone Kotlin 1.8.1

- Privacidad y términos ya explican la conexión IPC con Gateway Hub (antes hablaban del Modo MCP, tokens y relay).
- Toda la familia usa ya IPC: se borra del repositorio el relay de Cloudflare (`relay/`), que ninguna app usa.

# Stone Kotlin 1.8.0

- **Conexión IPC con Gateway Hub** sustituye al Modo MCP: Stone ya **no abre el puerto 8765 ni tiene enlace público,
  relay ni tokens**. Sus herramientas solo llegan a **Arka** por IPC nativo de Android: permiso de firma, comprobación
  de que quien llama es el paquete oficial de Arka y, desde que Arka abre sesión, cada petición y respuesta firmadas
  (HMAC-SHA256 con una clave por sesión que vive solo en memoria).
- En **Ajustes › Sistema › Conexión IPC con Gateway Hub**: un único interruptor (apagado de fábrica; Arka puede
  encenderlo con tu toque allí), el indicador de seguridad, «Ir al Hub» y la actividad reciente.
- Arka llama con lectura y escritura; borrar una lista sigue pidiendo tu «sí» en el teléfono. Apagar la conexión detiene
  los trabajos en segundo plano.
- Se van la pantalla de tokens, la analítica por token, «Permitir MCP local», «Redireccionar a Hub» y la herramienta
  `stone_metrics` (medía el servidor y el relay). Las demás herramientas no cambian.
- Los enlaces de Modo MCP que hubieras pegado en Claude o ChatGPT dejan de funcionar: ahora se entra por Arka.
- **Más ligera:** el APK pasa de 4,38 MB a 4,16 MB.

# Stone Kotlin 1.7.38

- **Géneros: ordenar por cuántas canciones tienen.** El botón junto a «N géneros» ofrece Nombre (A–Z o Z–A), Más
  canciones primero y Menos canciones primero. «Desconocido», «Unknown» y similares se juntan con «Sin género», que va
  siempre al final: no es un género. Reglas puras en `core/GenreOrder.kt`, con pruebas.
- **«Solo Hub»:** con «Redireccionar a Hub» encendido, el Modo MCP solo responde al hub (por el relay). Otra app del
  teléfono que llame directo al puerto 8765 recibe «no permitido», aunque tenga un token.
- **Historial de accesos del Modo MCP:** quién intentó usar Stone (dirección, respuesta y herramienta; nunca el token
  ni los argumentos), las últimas 200, solo en el teléfono. Se ve en Arka › MCP › Puertos, con aviso si alguien insiste.

# Stone Kotlin 1.7.37

- **Herramientas rápidas solo con los modos de sonido**: Ahorro de batería, Balanceado, Cine y Dormilón. Diagnóstico de
  rendimiento, Temporizador y Modo MCP salen de ahí y siguen en Ajustes (Sistema y Reproducción).
- **Adiós a Ajustes › Iconos de inicio**: Herramientas rápidas ya no se configura; muestra siempre los cuatro modos, con
  el activo resaltado.
- **Adiós a Ajustes › Widgets**: el widget del reproductor sigue existiendo; se añade como cualquier widget, manteniendo
  pulsado el escritorio › Widgets › Stone.

# Stone Kotlin 1.7.36

- **Vuelve Ajustes › Modo MCP (agentes de IA)**, como en 1.7.29: pestañas General y Analítica, **Activar MCP**,
  **Permitir MCP local**, **Redireccionar a Hub**, **Crear token** con sus permisos, caducidad y herramientas, y la lista
  de tokens (pausar, revocar, configurar). Con los colores actuales de Stone.
- **Sigue funcionando con Arka**: su «Activar MCP» enciende o apaga «Redireccionar a Hub» (el token y el enlace del hub
  no cambian). Para que Lucía use las herramientas de Stone en el teléfono hay que tener encendido
  **Permitir MCP local** (o la redirección).
- **Horizontal más limpio**: el riel izquierdo deja solo la mascota, el botón de herramientas (luna u onda según el modo
  activo, abre Herramientas rápidas) y Ajustes. Ordenar pasa junto a las carpetas, arriba de la lista; el ecualizador
  sigue en ⋮.

# Stone Kotlin 1.7.35

- **Horizontal, menú de opciones sólido**: el panel derecho (Agregar a la lista, Compartir, Velocidad…) tapa ahora todo
  el reproductor acoplado, con fondo opaco y un velo más oscuro; ya no asoma la barra de tiempo por su lado.
- **Pestañas sin letras cortadas**: más margen y los bordes se desvanecen donde hay más pestañas.
- **Riel izquierdo unificado**: iconos de contorno y el activo como píldora dorada con icono oscuro, igual que las
  pestañas y Herramientas rápidas.
- **Portada más grande y con sombra** en el panel de reproducción: favorito y ⋮ pasan a las esquinas y el título va en
  una línea.

# Stone Kotlin 1.7.34

- **Ajustes ya no se cierra al deslizar hacia abajo**: arrastrar solo desplaza la lista. Para salir, el gesto de
  retroceso de Android: en una subpantalla vuelve al menú y en el menú cierra Ajustes.
- **Animaciones cortas**:
  - **Zoom desde el icono**: al tocar el mini‑reproductor, «Reproduciendo ahora» crece desde su portada (0,24 s).
  - **Empuje** en las subpantallas de Ajustes (Temas y personalización, Modo MCP…): entran desde la derecha y salen
    al volver.
  - **Cambio de pestaña** en Canciones, Playlists, Carpetas…: la nueva entra desde su lado.
  - **Cabecera que encoge** al bajar por la lista (junto con el buscador que se pliega).
  - Cerrar el reproductor sigue siendo inmediato, para no chocar con el gesto de retroceso.
- **Widget renovado** (misma estructura: portada, título, artista y los 4 controles):
  - Contenido centrado, sin el hueco vacío de abajo.
  - Play/Pausa en un círculo del color de acento (dorado de fábrica) y portada con esquinas de 16 dp.
  - Fondo oscuro translúcido teñido con el color de la portada, borde sutil y la mascota elegida arriba a la derecha.
  - Sin nada sonando: solo «Toca para abrir Stone» y el botón de play, que abre Stone; sin botones que no hagan nada.

# Stone Kotlin 1.7.33

- **Sin ventana flotante (PiP)**: al salir del reproductor con el gesto de inicio o de regresar, Stone se cierra limpia;
  ya no queda una ventana pegada en una esquina. (Se quitó en 1.7.31; ahora una prueba impide que vuelva.)
- **Reproductor con atmósfera**: el fondo es un degradado con dos colores de la carátula (arriba y abajo) que se funde
  a negro, y la portada tiene una sombra suave.
- **Controles nuevos**: Play/Pausa en un círculo dorado grande; anterior y siguiente con |◀ ▶|, más pequeños; **Aleatorio**
  y **Repetir** a los lados (tenues hasta que se activan; Repetir alterna entre todo, una y apagado).
- **Barra de progreso fina** y redondeada, con un hueco limpio y un punto que crece al tocarlo.
- **Píldora de letras de cristal**: translúcida, sin icono, con la frase centrada en blanco. Tocarla o deslizar hacia
  arriba desde ella abre la letra completa.
- Cabecera más sutil («REPRODUCIENDO AHORA» al 60 %, alineado con la flecha) y título más grande.
- **Temas y personalización ordenado** en una vista previa en vivo y tres pestañas: Apariencia, Reproductor e Identidad.
  - Temas: **Negro AMOLED**, **Carbón** (antes «Negro»), Gris y Medianoche primero; los nombres ya no se cortan y
    asoma la siguiente tarjeta.
  - Un solo bloque de color de acento: los colores rápidos y «Mío» (rueda de color) abre la paleta y el mezclador.
  - «Igual que el acento» se lee completo. Forma de portada: Cuadrada, Redonda (con el interruptor **Girar al
    reproducir**) o Pantalla completa.
  - Nombre de la app y «Crear acceso directo» juntos en una tarjeta, con la nota de Android en letra pequeña.
    «Restablecer personalización» queda discreto al final.

# Stone Kotlin 1.7.32

- **Papelera sin diálogos colgados**: mientras un archivo se borra, su fila muestra un círculo de progreso y no se puede
  volver a eliminar (ni «Vaciar»). La canción sale de la lista y aparece «La papelera está vacía» solo cuando el
  archivo ya no está en el teléfono. Si la canción deja la papelera con el aviso abierto, el aviso se cierra solo.
- Si Android no deja borrar el archivo (permiso de carpeta, o cancelas su propio aviso), la canción se queda en la
  papelera y Stone lo avisa, en vez de darla por eliminada.
- **Papelera más clara**: subtítulo más corto («Restaura o borra permanentemente del dispositivo»), «Vaciar» como píldora
  roja suave, botones redondos con fondo y separados (mantén pulsado para ver su nombre), y cada fila muestra artista,
  duración y tamaño del archivo.
- En «¿Eliminar para siempre?», «Cancelar» queda neutro y «Eliminar para siempre» es un botón rojo.

# Stone Kotlin 1.7.31

- **Un solo color de acento**: el dorado del pingüino. Se va el azul eléctrico: la pestaña activa, la vista elegida, la
  selección y los botones de los editores de etiquetas usan el mismo dorado (o el color que elijas en Personalizado).
- **Fondos con profundidad**: negro #0B0B0D de fondo, gris carbón #1C1C21 en tarjetas y #282830 en bordes (tema Oscuro).
- **Cabecera limpia**: arriba solo el pingüino, el botón de onda y Ajustes. Batería, Balanceado, Cine, Dormilón,
  temporizador y el resto pasan a **Herramientas rápidas** (toca la onda); la onda lleva el icono del modo activo en
  dorado. Se siguen eligiendo en Ajustes › Atajos.
- **Iconos de una sola familia** (contorno, mismo grosor) en toda la app. La fuente de iconos anterior se retira.
- **El buscador se pliega** al bajar por la lista y vuelve al subir.
- **Lista más ligera**: filas más bajas y sin tarjeta; solo la canción que suena tiene fondo, con el **color de su
  carátula** en degradado. La insignia **LETRAS** es pequeña, translúcida y va junto al título, así los artistas quedan
  alineados. Las canciones sin carátula muestran un degradado propio en lugar de un cuadro gris.
- **Mini‑reproductor flotante**: separado de los bordes, esquinas redondeadas, sombra, color de la carátula, una línea
  de progreso de 2 px abajo y el **artista** en lugar de «Toca para reproducir». El botón de reproducir va en dorado.
- **Sub‑barra con 3 botones** en lugar de 5: Carpetas (agregar o ver), Ordenar y un único botón que alterna Grande,
  lista y compacta. Videos también usa el botón único de vista.
- Se retira la **ventana flotante** (imagen en imagen) de los videos.
- App más ligera: 4,49 MB → 4,28 MB.

# Stone Kotlin 1.7.30

- **El Modo MCP lo controla Arka**: se quita la pantalla «Modo MCP» de Stone (Activar MCP, Permitir MCP local,
  Redireccionar a Hub, Crear token, la lista de tokens, Actividad y Analítica). Activarlo, permitirlo en local para
  Lucía y crear tokens para cada IA se hace en **Arka › MCP** (Arka 0.2.0). Ajustes › Modo MCP solo muestra el estado
  y el botón «Abrir Arka».
- Si Stone ya estaba conectada al hub, sigue conectada con el mismo enlace. Los tokens LLM y Hub creados en Stone dejan
  de funcionar: crea uno por IA en Arka › Agentes.
- Lucía usa todas las herramientas de Stone por el mismo canal que el resto de la familia (sin el «MCP local» aparte).
- Se retira la variante «Stone Prueba» (`luciaPreview`) y su APK.
- App más ligera: 4,58 MB → 4,49 MB.

# Stone Kotlin 1.7.29

- **Mascotas nuevas**, todas con auriculares amarillos: **Nutria** (sustituye al zorro), Koala, Pingüino (la de fábrica) y
  Panda. Se ven como icono de la pantalla de inicio y dentro de Stone (cabecera, menú lateral, «Acerca de»); se eligen en
  Personalizado › Mascota. Si tenías el zorro, pasa solo a la nutria.

# Stone Kotlin 1.7.28

- **«Permitir MCP local» en tu Stone de siempre**: el interruptor de Stone Prueba 1.7.27 llega a Stone normal (Ajustes →
  Modo MCP). Con él, el modelo de Lucía (Gateway Hub 0.0.32) puede buscar en tu biblioteca y saber qué suena, sin internet.
  Se instala encima de Stone 1.7.26 con la misma firma que Gateway Hub y el resto de la familia.

# Stone Prueba 1.7.27

- Stone Prueba se instala junto a Stone y permite que Lucía Prueba consulte su biblioteca y el reproductor por MCP local, con el relay apagado.

# Stone Kotlin 1.7.26

- **Lucía (Gateway Hub) controla Stone sin internet**: con «Redireccionar a Hub» activado, Lucía usa las herramientas de
  Stone en el teléfono, con las mismas reglas que por MCP: aleatorio, repetir, poner una lista por su nombre, qué está
  sonando, añadir a favoritos, apagar la música en N minutos, ecualizador y cuántas canciones tienes.

# Stone Kotlin 1.7.25

- **Conectar todas** (Gateway Hub 0.0.21): con un toque en el Hub se activa en Stone «Redireccionar a Hub» y queda
  vinculada, sin entrar en Stone. Solo lo puede pedir una app firmada por el mismo desarrollador.

# Stone Kotlin 1.7.24

- **Órdenes del Asistente** (FAMILIA.md §10): «reproduce música» con la orden estándar de Android (cualquier asistente;
  sin búsqueda = toda tu música en aleatorio, «de Soda Stereo» = lo que coincida, sin tildes, el artista primero) y
  **«mis recomendaciones del día»**, orden propia de la familia solo para apps con la misma firma: una mezcla de 30
  canciones con favoritas y las más escuchadas más una pizca de azar, igual todo el día y distinta al siguiente
  (`core/VoicePlay`). Funciona también con Stone cerrado: suena en cuanto carga la biblioteca. Nunca videos.
- **Repositorio limpio:** fuera los restos de la versión web (Expo/React Native): guías para levantar la web, notas
  de la copia 1.3.2, `test_result.md`, `design_guidelines.json`, mapas con rutas de Windows, planes viejos de
  1.4–1.6 y un APK de compilación guardado por error. La app no cambia. Todo queda en la historia: respaldo
  completo en el commit `a115471` y el último estado con esas notas en `4f880a7`.

# Stone Kotlin 1.7.23

- **Abrir con Stone:** desde Luma, un administrador de archivos u otra app, «Abrir con…» ofrece Stone para videos y
  música. Se reproduce al momento en el reproductor completo, aunque el archivo no esté en tu biblioteca.

# Stone Kotlin 1.7.22

- **Crear token pregunta «¿Qué vas a conectar?»:** **LLM** (el enlace se pega directo en Claude, ChatGPT…) o
  **Hub** (se pega en Gateway Hub, que solo hace de puente; los permisos los sigue poniendo Stone).
- **Uso del token:** describe para qué es (hasta 300 caracteres); el hub lo muestra.
- **Redireccionar a Hub:** al activarlo, Gateway Hub administra todo (permisos, caducidad, soporte y analítica). No
  hace falta «Activar MCP»; tus tokens y la Analítica se ocultan y vuelven tal cual al apagarlo. **Ir al Hub** copia
  el enlace y abre la app Gateway Hub, que además puede vincular Stone sola (solo si está firmada como Stone).
- Necesita Gateway Hub 0.0.11 para vincularse sola.

# Stone Kotlin 1.7.21

- **«Modo API» pasa a llamarse «Modo MCP»** en los seis idiomas, en los textos de ayuda y en los mensajes que
  reciben las IA, porque lo que Stone ofrece es un servidor MCP. Todo funciona igual: mismo enlace y mismos tokens.
- Compatible otra vez con Gateway Hub MCP 0.0.2: en Modo MCP toca **Copiar** y pega el enlace en la pestaña Apps del hub.

# Stone Kotlin 1.7.20

- **Vuelve el Modo API de antes:** Stone se conecta otra vez directamente a la IA a través del Worker
  `stone-relay` de Cloudflare, con su enlace fijo, sin pasar por Gateway Hub.
- **Vuelven General y Analítica:** Activar MCP, **Crear token**, pausar y configurar cada token, y las gráficas de
  solicitudes por minuto.
- Se quita todo lo de Gateway Hub dentro de Stone (vinculación, paquetes y su tarjeta).
- El reproductor no cambia: se mantiene que las copias de seguridad de otras apps no salgan en la biblioteca.

# Stone Kotlin 1.7.19

- **Ya no hay nada que aprobar:** los permisos que manda Gateway Hub (solo puede mandarlos la app Gateway firmada por
  el mismo desarrollador) se activan solos. Antes había que pulsar **Aprobar** en Stone.
- **Nada pide confirmación en la pantalla**, ni siquiera borrar: si quieres que te pregunten, lo pregunta tu IA
  (Claude y ChatGPT preguntan antes de usar una herramienta). Para cortarlo todo: **Desconectar de Gateway Hub**.
- Necesario para el hub compartido de Gateway Hub 0.0.9 (copiar un enlace, pegarlo en la IA y escribir un código).

## Fase 7

- **Adiós al relay:** se borra la carpeta `relay/` (Worker `stone-relay`). Stone llega a las IA solo a través de
  Gateway Hub. El Worker `stone-relay` que quede en tu Cloudflare ya no se usa y se puede borrar.

# Stone Kotlin 1.7.18

- **Las copias de seguridad automáticas de otras apps ya no aparecen como canciones** («AutoBackup_…» con «All data
  backup», «AutoPlaylist_…» con «Playlist backup»). Stone no las crea: las deja otra app y Android las indexa como audio.
  Stone las oculta siempre; los archivos no se tocan.

## Gateway Hub: fases 2 a 6 (Stone como proveedor)

- **Paquetes de ejecución** en Ajustes › Modo API › Gateway Hub · paquetes: Gateway Hub ofrece permisos firmados
  (leer, revisar, escribir, modificar, revertir) para un agente y un tiempo. Los de solo lectura se activan solos; los
  demás esperan a que pulses **Aprobar**. Puedes **Rechazar** o **Revocar** cualquiera.
- Borrar sigue pidiendo confirmación en la pantalla de Stone, aunque el paquete lo permita.
- El puente con Gateway Hub ya no necesita «Activar MCP» ni «Redirección hub». Para cortarlo: **Desconectar de Gateway
  Hub** (se puede volver a permitir).
- Gateway puede cancelar una petición en curso, por ejemplo una confirmación que nadie ha respondido.
- Fase 3: Stone acepta varios paquetes candidatos por llamada (el hub elige cuáles podrían cubrirla).
- Fase 4: se quita la tarjeta **Cloudflare** de Modo API. Stone ya no guarda ningún token de Cloudflare (el que guardó la
  1.7.15 se borra al abrirla) ni lo comparte con Gateway Hub: el hub se publica y se actualiza desde Gateway, con un token
  que se usa una vez y se olvida.
- **Fase 6: Stone es solo proveedor de Gateway Hub.** Se retiran el servidor MCP HTTP, el enlace público (relay), los
  tokens propios, la Analítica, «Activar MCP», «Redirección hub», «Solo con Stone abierta» y el canal HubLink.
  - Ajustes › **Gateway Hub** (antes Modo API): estado que comunica Gateway, paquetes (aprobar, rechazar, revocar),
    «Desconectar de Gateway Hub» y la actividad de los agentes.
  - El modo seguro lo elige Gateway Hub y Stone lo aplica: en modo seguro solo responde con Stone en pantalla.
  - La herramienta `stone_metrics` desaparece (las métricas están en Gateway Hub). Las demás herramientas no cambian.
  - Los agentes que usaban un enlace de Stone (`stone-relay…/d/…/mcp?token=stn_…`) deben pasar a un enlace de Gateway
    Hub. El Worker `stone-relay` puede borrarse cuando no quede ninguna Stone anterior instalada.
- Sin APK todavía.

# Stone Kotlin 1.7.17

- Sin cambios visibles. Preparación de la arquitectura con Gateway Hub centralizado (fase 1b):
  - El manejo de MCP sale del servidor HTTP a un despachador propio, sin red (`automation/provider/McpDispatcher.kt`).
    El servidor HTTP lo usa igual que antes, y el puente con Gateway ya no depende de él.
  - El puente con Gateway Hub (`automation/provider/`) usa los permisos que Gateway delega en cada petición, recortados a
    lo que Stone permite: por ahora, solo lectura. Ya no depende del token «Gateway Hub» de Stone; ese token solo cuenta
    para el enlace público mientras exista.

# Stone Kotlin 1.7.16

- **Puente local con Gateway Hub** (fase 1 de la migración a un solo endpoint MCP): la app Gateway Hub del mismo
  teléfono puede listar las herramientas de Stone y ejecutar su herramienta de prueba (`stone_help`) por IPC de Android,
  sin pasar por internet. Detalles en `docs/MCP.md` › Puente local.
  - Solo Gateway Hub firmado por el mismo desarrollador, comprobado por Android en cada mensaje.
  - **Solo lectura**: las herramientas que cambian algo no aparecen y se rechazan.
  - Necesita «Redirección hub» y Modo API activados. Apagar «Redirección hub» lo cierra.
- Nada cambia en el enlace público, el relay ni Cloudflare.

# Stone Kotlin 1.7.15

- **Cloudflare (túnel y hub)** en Ajustes › Modo API: pega o **actualiza tu token de la API de Cloudflare** (por ejemplo,
  cuando caduque a los 7 días). Muestra cuántos días le quedan y avisa en amarillo a partir de 2 días.
  - Se guarda cifrado con el Keystore y se comparte con **Gateway Hub 0.0.6**: si lo actualizas en una app, vale para
    las dos. Solo pasa entre apps del mismo desarrollador y con «Redirección hub» activada.
  - **Comprobar túnel:** busca el relay (`stone-relay`) en tu cuenta y te dice si es el que usa Stone.
  - **Crear token en Cloudflare** abre la página de Cloudflare con el permiso necesario ya elegido (Workers Scripts › Editar).
- **Crear token** pregunta primero **para qué es**: *para un hub* (se llama «Gateway Hub» y su enlace va en Gateway Hub,
  nunca en un chat) o *para una IA* (Claude, ChatGPT…).

# Stone Kotlin 1.7.14

- **Modo seguro de Gateway Hub** (Ajustes › Modo API › Gateway Hub › «Solo con Stone abierta»): con el
  interruptor activado, Stone atiende MCP solo mientras está en pantalla. Al salir de Stone se cortan el
  servidor y el enlace público (las peticiones pendientes se cancelan) y vuelven solos al abrirla de nuevo.
  Desactivado, todo funciona como antes, también en segundo plano.
- La app **Gateway Hub 0.0.5** cambia este interruptor desde su propio ajuste *Modo de funcionamiento*
  (Modo seguro o MCP en segundo plano). Solo lo acepta de apps firmadas por el mismo desarrollador, y nunca da
  enlaces ni tokens por ese canal.

# Stone Kotlin 1.7.13

- **Redirección hub** (Ajustes › Modo API › Gateway Hub): con el interruptor activado, la app Gateway Hub de este
  teléfono vincula Stone sola al escanear, sin copiar ni pegar. Hay tres cerrojos y hacen falta los tres:
  - un permiso de Android que solo tienen las apps firmadas con la misma clave;
  - Stone vuelve a comprobar la firma de quien llama;
  - tu interruptor.
- Viene apagada. Si la desactivas, Stone deja de responder al hub. Revocar el token «Gateway Hub» corta el acceso.

# Stone Kotlin 1.7.12

- La app **Gateway Hub** encuentra Stone con su escáner (Stone se declara como la app `music_`) y su botón
  «Abrir y vincular» abre directamente Ajustes › Modo API. Ser encontrada no activa nada: decides tú en Stone.
- Seguridad: cualquier app que abra Stone con esa acción solo consigue mostrar Modo API (Stone no lee nada
  de la petición). La app del hub comprueba la firma de Stone antes de marcarla como «Mismo desarrollador».

# Stone Kotlin 1.7.11

- Stone y el hub MCP pasan a ser dos aplicaciones separadas: el hub vive en
  [SiriusMagic/Gateway-Hub-MCP](https://github.com/SiriusMagic/Gateway-Hub-MCP). Stone conserva el
  interruptor de la API, su token y las confirmaciones en el teléfono; el hub genera los enlaces de
  cada IA y lleva las métricas de todas las apps.
- Nueva tarjeta en Ajustes › Modo API › **Gateway Hub › Vincular**: crea o reutiliza el token
  «Gateway Hub», copia su enlace y abre el panel del hub para pegarlo, sin pasar por ningún chat.
  Revocar ese token en Stone corta el hub al instante.

# Stone Kotlin 1.7.10

- Seguridad: Stone ya no envía nada sin cifrar. Se quitó la última excepción (127.0.0.1) y las portadas
  solo se descargan por HTTPS.
- Se eliminó por completo el acceso por Wi-Fi (HTTP sin cifrar), que seguía en el código aunque no se
  mostraba. El servidor MCP solo escucha dentro del teléfono; desde fuera se llega solo por el enlace
  cifrado. Los ajustes antiguos sin pantalla (Wi-Fi, puerto, token solo en cabecera) se borran.
- El enlace del relay nunca se conecta sin cifrar.
- Relay (ya publicado): solo HTTPS, cabeceras de seguridad, como máximo 120 peticiones por minuto por
  cliente, cuerpo de hasta 1 MiB y registro de intentos de quedarse con el enlace de otro teléfono.
- Código sin uso eliminado y carpetas reorganizadas por función (ver `ARQUITECTURA.md`). Los widgets y
  las alarmas siguen funcionando tras actualizar.
- Dependencias revisadas contra OSV.dev: Guava pasa a 33.7.2 (CVE-2026-102554). Ver `DEPENDENCIAS.md`
  y `THIRD-PARTY-SERVICES.md`.

# Stone Kotlin 1.7.9

- Seguridad con varios agentes: cada petición usa solo los permisos de su token (antes, con varios agentes a la
  vez, `stone_help` podía mostrar a un token de solo lectura herramientas de otro). Cada agente ve solo su
  actividad y sus trabajos; un trabajo se detiene si su token se revoca, pausa o caduca.
- Un agente con un token erróneo ya no bloquea a los demás: los intentos se cuentan por origen real del cliente
  y un token válido nunca queda bloqueado.
- Sin acciones duplicadas por tiempo de espera: lo que esperó demasiado no se ejecuta (503, «no se cambió nada»)
  y un cambio repetido tras un 504 devuelve el primer resultado. Cola del enlace limitada (64).
- El enlace deja de reconectar cuando el relay responde un error que no cambiará y, ante fallos de red, espera
  hasta 5 min y vuelve a intentar al recuperar la red (antes: cada 30 s sin fin).
- Nueva herramienta `stone_metrics`: solicitudes por ruta, códigos HTTP, métodos MCP, latencia, esperas en cola,
  reconexiones y tiempos de espera del relay, sin guardar tokens, direcciones ni argumentos.
- Relay (requiere `npx wrangler deploy`): envía la dirección del cliente y avisa al teléfono de cada 504.

# Stone Kotlin 1.7.8

- Modo API más simple: solo dos pestañas. General: «Activar MCP», «Crear token» y una tarjeta por token con
  nombre, enlace (copiar) y Revocar · Pausar · Configurar. Analítica aparte, con la actividad debajo.
- Crear token: nombre, su enlace, duración, modo y herramientas (categorías plegadas) en una sola pantalla;
  al guardar se copia el enlace. Nuevo «Pausar»: el token se rechaza hasta reanudarlo, sin cambiar su enlace.
- Se quitan las pestañas Herramientas, Seguridad y Enlace: los permisos son por token, la red local (HTTP sin
  cifrar), el puerto y las configuraciones manuales desaparecen. Revocar pide confirmación y borra el token.

# Stone Kotlin 1.7.7

- APK completo (sin optimizar): `Stone-1.7.7-completo.apk`.
- Arreglo: si el Android Keystore perdía su clave, la nueva clave del relay no se guardaba y el enlace público dejaba de funcionar.
- Modo API › Actividad › Analítica: solicitudes por minuto de todos los agentes o de cada token (última hora
  o 24 h): total, media y pico por minuto, errores y denegadas, gráfico de barras (toca una barra para ver su
  hora y cifras) y llamadas con token erróneo. Se guarda en el teléfono.
- «Configurar token»: editor de cada token con nombre, modo, caducidad, herramientas permitidas por categoría
  (solo para ese token; Stone las comprueba en cada solicitud y el agente deja de verlas) y su propia analítica.
  Revocar pide confirmación.
- Ecualizador «Según el género»: con el ecualizador encendido, cada canción aplica el ajuste de su género
  (Electrónica, Rock, Latín, Heavy metal…) al empezar. Las canciones sin género usan tu propio ajuste, que nunca
  se sobrescribe. También desde la API: equalizer_set_by_genre.
- Seguridad del Modo API: los tokens y la clave del relay se guardan cifrados con una clave del Android
  Keystore (se borra la copia antigua en texto plano). Interruptor «Token dentro del enlace»: apagado, los
  enlaces no llevan el secreto y solo se acepta Authorization: Bearer. Las sesiones SSE exigen el token en cada
  mensaje, pertenecen al token que las abrió y se cierran al revocarlo o rotarlo. Aviso de que la red local
  usa HTTP sin cifrar.
- Modo API: cada token muestra su propio enlace con botón de copiar, para dar uno distinto a cada agente
  (pueden trabajar a la vez). Caducidad por token: sin fecha, 7, 30, 90 días, 1 año o personalizada, también
  al editar (renueva un token caducado).
- Agentes: lrclib.net e iTunes se consultan con pausas compartidas; ante un HTTP 429 Stone espera y, si
  sigue, responde RATE_LIMITED con los segundos a esperar y las canciones pendientes.
- Lotes de más de 10 canciones pasan a segundo plano (jobId) con progreso y resultado por canción; esperan
  solos ante límites y se pueden reanudar o cancelar. Ya no caducan por el tiempo del enlace.
- Nuevas herramientas: stone_activity (últimas llamadas y errores, guardadas aunque Stone se cierre),
  stone_troubleshoot (diccionario de soluciones por código y flujos recomendados), stone_job_status /
  resume / cancel, metadata_suggest_tags_many (géneros en lote solo con confianza ≥ 0,8) y
  metadata_prepare_write (pedir el permiso de Android una vez antes de un lote).
- Las búsquedas de letras y etiquetas usan los datos actuales del archivo: ya no hace falta reescanear tras
  cambiar un título. Avisan TITLE_HAS_EXTRAS con el título limpio sugerido; metadata_rename stripExtras=true
  quita "lyrics", "official video", "slowed + reverb", "| canal"… y conserva remix, live, acoustic, sped up.
- Las letras guardadas por agentes también se escriben dentro del archivo cuando Android lo permite.
- Al guardar o borrar letras, también se guardan o se quitan dentro del archivo de la canción (MP3,
  FLAC y M4A). Al compartir la canción o abrirla en otro reproductor, la letra va incluida, con sus
  tiempos si es sincronizada. Stone avisa si se guardó en el archivo o si el formato no lo admite.
- Stone lee letras incrustadas también en FLAC y M4A (antes solo en MP3).
- Editar título, artista, álbum o género ya no toca las letras guardadas en el archivo.

# Stone Kotlin 1.7.6

- Arreglo: al tocar una canción, la marca ya no salta a la primera de la lista y vuelve; la canción
  tocada queda marcada hasta que el reproductor la tiene cargada.
- Arreglo: Stone se cerraba al abrir un vídeo en vertical (desde el mini reproductor). La fila de
  botones redondos se desplazaba dentro de otra fila desplazable; ahora solo se desplaza una.
- Letras sincronizadas en el reproductor: el recuadro bajo los controles muestra una frase y, al
  cambiar, sube suavemente mientras la siguiente entra desde abajo (650 ms). Sigue la posición real
  del audio: al adelantar, retroceder, pausar o cambiar la velocidad se actualiza al instante.
- LRC: marcas por palabra (`<mm:ss.xx>`), líneas vacías como pausa instrumental (♪) y marcas
  repetidas sin saltos. Las letras sin tiempos ya no marcan la última línea como actual.
- En la vista completa de letras, tocar una frase salta a ese momento de la canción.
- Con "Quitar animaciones" de Android, las letras cambian sin movimiento.

# Stone Kotlin 1.7.5

- Arreglo del cierre en vertical: Kotlin 2.4 era más nuevo que el optimizador R8 del APK, que no
  entendía su código y podía generar un APK que fallaba. Se usa Kotlin 2.3.21, que R8 sí entiende.

# Stone Kotlin 1.7.4

- Arreglo: la 1.7.3 se cerraba al reproducir música. Se vuelve al motor de reproducción probado
  (Media3 1.6.1) y al SDK objetivo 35; el resto de actualizaciones se mantiene.
- Si Stone vuelve a cerrarse, el error queda guardado en Ajustes › Sistema › Diagnóstico para copiarlo
  o compartirlo.
- El icono de luna del volumen sale solo en Dormilón (antes aparecía en cualquier modo con ganancia baja).
- Dormilón: volumen máximo 10 % y ganancia suave (80 %). Cine al tope (300 %, ganancia 100 %) y Ahorro de
  batería al 100 % sin cambios. Los iconos de cada modo son los mismos en toda la app.
- Ajustes: el gesto de volver (deslizar desde el borde) regresa al menú de Ajustes en vez de cerrarlo.
- Reproductor: deslizar hacia arriba desde la zona de Letras abre las letras; desde el centro, las
  recomendaciones.

# Stone Kotlin 1.7.3

- Dependencias al día: Android Gradle Plugin 8.13.2, Kotlin 2.4.21, SDK 36, Compose BOM 2026.06.01,
  Activity 1.13, Lifecycle 2.10, Media3 1.11.1, coroutines 1.11, OkHttp 5.3.2. (Lo siguiente, Compose
  1.12 y Lifecycle 2.11, exige SDK 37 y AGP 9.1: queda para otra migración.)
- MCP más seguro: tokens `stn_` de 256 bits con caducidad opcional, bloqueo temporal (429) tras
  intentos con token incorrecto, límite de cabeceras y respuestas sin caché.
- Código reorganizado en archivos pequeños (Ajustes, reproductor de vídeo, biblioteca) y mapa
  `android-native/MAP.md` para trabajar leyendo solo lo necesario.
- Vídeo en horizontal rediseñado: título con HD, subtítulos, lista y menú; accesos con texto a los
  lados (Girar, Tamaño | Repetir, Reproducción en segundo plano, Mudo); barra de tiempo y fila
  candado · anterior · −10 · pausa · +10 · siguiente · velocidad · ventana flotante. Panel lateral
  con la lista de vídeos y menú lateral con temporizador, modo nocturno, brillo, volumen,
  ecualizador, audio, propiedades y compartir. Bloqueo de pantalla y modo nocturno.
- Vídeo en vertical: carrusel de botones redondos (los elegidos en Ajustes › Vídeo, más bloqueo y
  modo nocturno), velocidad junto a la barra y fila ventana flotante · anterior · pausa ·
  siguiente · pantalla completa. Al cerrar el reproductor, la rotación vuelve a ser automática.
- Niveles de audio rediseñado: tarjetas Dormilón / Balanceado / Cine / Personalizado (tocar una
  la activa), etiqueta "Activo", volumen máximo y ganancia con su valor, y restablecer arriba.
- Ajustes ocupa toda la pantalla (antes dejaba un hueco abajo).
- Editor de etiquetas: "Completar automáticamente" busca la canción en el catálogo público de iTunes
  y rellena nombre, artista, álbum, género y portada (se guarda solo al pulsar Guardar). MCP:
  `metadata_suggest_tags`.
- Ajustes reordenados por secciones: Biblioteca, Audio, Vídeo, Notificaciones, Temas y
  personalización, Sistema y Ayuda. Tema y Personalizado son ahora una sola página, con los temas
  en miniatura arriba.
- Notificaciones en su propia sección: avisos de canciones y/o vídeos nuevos, al momento o en un
  resumen diario a la hora que elijas, y un recordatorio musical diario a su propia hora. Los
  avisos programados se restablecen tras reiniciar el teléfono.
- Letras: deslizar hacia arriba en el reproductor las abre. Se abren a pantalla completa (antes a
  media altura), con el color de la portada, la canción arriba y la línea actual marcada según el
  tiempo; editar, borrar y "seguir la canción" pasan a una cápsula flotante abajo a la derecha.
- Letras vacías: se quita la lupa (navegador); "Buscar automáticamente" pasa a ser el botón
  principal, en amarillo. Su diálogo sigue ofreciendo "Buscar en la web" si no encuentra la canción.

# Stone Kotlin 1.7.2

- Letrero "LETRAS" y lista "Con letras": ahora cuentan las letras guardadas en Stone (a mano, de
  lrclib.net o del navegador) y las incrustadas en los archivos del escaneo del dispositivo, que se
  leen en segundo plano una sola vez. El letrero también aparece en la Fila.

- Forma de portada (Ajustes › Personalizado y MCP `appearance_set_artwork_shape`): redonda que gira
  mientras suena, cuadrada, redonda sin girar o pantalla completa. El mini reproductor también la
  usa y su botón de pausa tiene un anillo que se llena con el avance de la canción.
- Tipo de letra: Romana (por defecto) o Cursiva para toda la app (MCP `appearance_set_font_style`).
- Pestaña Géneros con tarjetas de color; el género se lee de MediaStore (Android 11+) y de las
  etiquetas de las carpetas, entra en la búsqueda y en `library_browse` (`kind: genres`).
- Widget de pantalla de inicio (4×2) con portada, título, anterior / reproducir / siguiente / me
  gusta; Ajustes › Widgets lo añade con un toque.
- Tema: cargar imagen de fondo y elegir el color de acento desde la propia página.
- Deslizar hacia arriba el mini reproductor abre "Recomendaciones para ti" (mismo artista, género
  o álbum, favoritas y más escuchadas).

# Stone Kotlin 1.7.1

- Navegador de letras en su propia ventana a pantalla completa (dentro de la hoja se veía en
  blanco), con barra de carga y aviso si la página no carga.
- Notificación de archivos nuevos: ahora funciona (antes el interruptor no hacía nada); pide el
  permiso de notificaciones en Android 13+.
- Biblioteca: se quitan las pestañas Películas y Shorts (todos los vídeos van a Vídeos) y hay un
  separador entre Vídeos y Canciones.
- Iconos de inicio: se quitan Mezclar todo, Favoritos y Ecualizador.
- Personalizado: paleta de colores táctil; la foto de fondo tiene opacidad, modo Fondo de pantalla
  o Foco y vista previa.
- Playlists en tarjetas (Nueva playlist, Canciones favoritas, Recientemente reproducido, Más
  reproducido, Con letras) con portada, número y las dos primeras canciones; mantener pulsado
  cambia la portada.
- Mini reproductor: los tres puntos pasan a ser el modo de reproducción (Repetir todo → Repetir una
  canción → Mezclar todo).
- Fila: modos excluyentes, título "Repetir una canción" con la canción fijada arriba y el resto
  atenuado, texto oscuro sobre portadas claras y álbum junto al artista.
- Política de privacidad, términos y licencias actualizados (tokens, copias, lrclib.net,
  navegador de letras, acceso a todos los archivos, notificaciones).

# Stone Kotlin 1.7.0

- Letras: "Buscar automáticamente" (lrclib.net) muestra resultados con su porcentaje de
  coincidencia (título, artista y duración) y abre el elegido en el editor, sincronizado si existe.
- Navegador de letras: chips Google, Letras.com, Genius y Musixmatch. "Copiar" detecta la letra
  (también la parte oculta tras "Más" en Google), quita créditos como "Fuente: Musixmatch" o
  "Compositores" y vuelve al editor con la letra puesta.
- Modo API: `metadata_search_lyrics` (candidatos con confianza) y `metadata_fetch_lyrics` empareja
  cada resultado con su canción, guarda solo los seguros (`minConfidence`, 0.75 por defecto),
  devuelve `LOW_CONFIDENCE` con candidatos para el resto y acepta `choices` para guardar los elegidos.

# Stone Kotlin 1.6.9

- Modo API rediseñado en pestañas: General, Herramientas, Seguridad, Enlace y Actividad.
- Modos de acceso: Solo lectura, Lectura y escritura (solo lo crítico, como borrar una lista, pide
  aprobación) y Acceso completo (nada pregunta). Varios tokens, cada uno con nombre y modo propio;
  se pueden rotar o revocar por separado.
- Copia de seguridad antes de cada edición de etiquetas, letras o portadas: `metadata_history` y
  `metadata_undo` (también "Deshacer la última edición" en Seguridad).
- `dryRun` en todas las herramientas de edición; errores con código estable
  (`structuredContent.error.code`); resumen y barra de progreso en las operaciones por lote.
- Nuevas: `metadata_set_lyrics_many`, `metadata_fetch_lyrics` (lrclib.net) y `metadata_rename`
  (plantillas `{artist} - {title}`, `{n:2}`, limpieza de nombres técnicos de vídeo, regex).
- Android: un solo diálogo del sistema por lote y opción "Acceso a todos los archivos" para que
  no vuelva a preguntar.

# Stone Kotlin 1.6.8

- Modo API: casilla por herramienta en Opciones avanzadas (agrupadas por categoría, con
  "Marcar todas" / "Desmarcar todas"). Las desmarcadas desaparecen para el agente.
- Modo API: nuevas herramientas `library_set_favorite` (me gusta a cualquier canción o vídeo),
  `playlist_rename`, `playlist_delete`, `audio_get_levels`, `audio_set_level`,
  `audio_reset_levels`, `settings_get`, `settings_set_transitions` (sin pausas / crossfade),
  `settings_set_hardware_acceleration`, `settings_set_play_with_others` y `settings_set_option`.

- Modo API (MCP): permisos del enlace en Opciones avanzadas: "Solo lectura" (solo consultas) y
  "Permitir edición (escritura)". `tools/list` muestra solo lo permitido y las llamadas
  bloqueadas devuelven el motivo.
- Modo API: `metadata_get` y `metadata_update` ahora sirven para canciones y vídeos (título,
  artista, álbum, género; en vídeos también descripción, fecha y palabras clave) y aceptan una
  portada externa por URL (`coverUrl`). Nuevas `metadata_update_many` (muchos cambios con una
  sola aprobación) y `metadata_set_lyrics` (guardar o borrar letras, texto o LRC).

# Stone Kotlin 1.6.7

- Panel de volumen: barrita discreta (36 × 4 dp, gris claro) bajo el volumen, se cierra al
  deslizar hacia arriba y aparece/desaparece en 150 ms.
- Listas: elegir una portada desde la galería ahora sí la cambia (el diálogo olvidaba la lista
  al abrir la galería y la portada anterior quedaba en caché).
- Inicio: la barra de búsqueda queda fija bajo los iconos y se retira la lupa. Nuevos accesos
  opcionales en Ajustes › Accesos de inicio: Mezclar todo, Favoritos, Ecualizador, Temporizador
  y Modo API.
- Video: el carrusel de controles suma Retroceder 10 s, Avanzar 10 s, Repetir, Subtítulos,
  Ventana flotante y Silenciar (se ordenan y ocultan en Ajustes › Vídeo).
- Sobre Stone: "Calificarnos" abre el repositorio en GitHub, y Política de privacidad, Términos
  de servicio y Licencias de código abierto muestran su texto (español e inglés).
- Modo API (MCP): 26 herramientas nuevas (cola, aleatorio/repetir, favoritos, ecualizador por
  banda y preajustes, brillo/escala/orientación de video, ordenar y explorar la biblioteca,
  letras, canciones de una lista) y `stone_help` para buscarlas por intención.
- Modo API, conexión: un GET al enlace ya no devuelve solo "405": responde una guía con la lista
  de herramientas. Para agentes que no hablan MCP hay `GET /tools`, `GET /call/HERRAMIENTA` y
  `GET /health` (sin token). Los errores distinguen token ausente, token incorrecto y
  herramienta desconocida. Guía en `docs/MCP.md`.

# Stone Kotlin 1.6.6

- Los botones físicos de volumen vuelven a mostrar el panel de volumen de Stone dentro de la
  app; ya no aparece el panel de Android. Cada pulsación mueve un nivel de Android hasta el
  100 % y, por encima, 10 % de amplificación hasta el tope del modo.

# Stone Kotlin 1.6.5

- Corrige el enlace público del Modo API en el teléfono: Android bloqueaba la llamada interna de
  Stone a su propio servidor ("Cleartext HTTP traffic to 127.0.0.1 not permitted") y el agente
  recibía un error 502. El relevo ahora habla con el servidor local por un socket directo, y
  "Probar conexión" tiene permitido HTTP solo hacia el propio teléfono.

# Stone Kotlin 1.6.4

- El enlace del Modo API ya es público: el relevo está publicado y su dirección viene dentro de
  la app (`stoneRelayUrl` en `android-native/gradle.properties`). "Copiar enlace" entrega un
  enlace `https://…` que Claude y ChatGPT aceptan; ya no sale `127.0.0.1`.
- Comprobado contra el relevo publicado: inicio de sesión MCP, lista de 27 herramientas, una
  llamada real y rechazo de un token incorrecto.

# Stone Kotlin 1.6.3

- Modo API en dos toques: "Activar MCP" y "Copiar enlace". El enlace es fijo, lleva el token
  dentro y se pega en Claude o ChatGPT (Conectores › Añadir conector personalizado). "Cambiar
  enlace" lo revoca. Lo técnico (red local, puerto, prueba, configuraciones) queda en "Opciones
  avanzadas".
- Relevo propio (`relay/`, Cloudflare Workers): el teléfono se conecta hacia fuera, así que
  funciona en cualquier Wi-Fi o con datos, sin computadora. Se publica una vez y su dirección se
  pone al compilar (`-PstoneRelayUrl=…`); sin ella, el modo API funciona solo en el teléfono o la Wi-Fi.
- Comprobado de punta a punta con el SDK oficial de MCP a través del relevo.

# Stone Kotlin 1.6.2

- Corrige que Stone no se abriera tras actualizar (el lanzador llevaba a los ajustes de Android):
  si en la 1.6.0 se eligió un icono de color, la 1.6.1 quedaba sin ninguna entrada de inicio
  activa. Las entradas de inicio tienen nombres nuevos y el pingüino vuelve a estar activo.

# Stone Kotlin 1.6.1

- Modo API más compatible: token por cabecera, `X-Api-Key` o `?token=` en el enlace; CORS para
  clientes en navegador; transporte SSE antiguo (`/sse` + `/messages`) además de `POST /mcp`;
  puerto configurable; cada respuesta se identifica con `X-Stone-Server`. Botón "Probar conexión"
  que distingue si responde Stone u otro programa en el puerto, y botones para copiar el enlace con
  token, el enlace SSE, la configuración JSON y el comando de Claude Code. Comprobado con el SDK
  oficial de MCP por los tres caminos.
- Bienvenida en el primer inicio: "Elige tu idioma" y Empezar; después los permisos de música y
  vídeos (el escaneo arranca en cuanto se conceden, con la biblioteca cargándose debajo) y de
  notificaciones. Quien ya usaba Stone no la ve.
- Idiomas: portugués, francés, italiano y alemán completos, además de español e inglés. El primer
  inicio usa el idioma del teléfono si Stone lo tiene.
- Mascotas: pingüino, panda, koala y zorro. La elegida en Personalizado se ve dentro de Stone y
  como icono de la pantalla de inicio (icono adaptativo, con versión monocroma para temas).
- Reproducción sin pausas y Crossfade funcionan: sin pausas salta el silencio al principio y al
  final de cada canción; crossfade baja y sube el volumen entre canciones (1 a 12 s). Ambos en
  Ajustes de reproducción.
- Ajustes: Vídeo y Controles de vídeo están en una sola sección.
- Selector de vista (compacta, lista, grande): solo iconos.
- Opiniones y sugerencias rediseñado: tarjetas de tipo, contador de caracteres, botón punteado
  para capturas y envío según el tipo.
- Personalizado: acento libre ("Mío") con deslizadores de tono, saturación y brillo o código hex;
  colores naranja y turquesa nuevos; icono de inicio en 11 colores (el pingüino sobre fondo de
  color, cambia en la pantalla de inicio y en el cajón de apps).
- Temporizador para dormir: cuenta regresiva en vivo, botones +5 y +15 min, presets 15/45/90,
  "Al terminar esta canción", bajada gradual de volumen en el último medio minuto y memoria del
  último tiempo personalizado y de los interruptores.
- Modo API: herramientas `appearance_set_look`, `appearance_reset_look`, `player_sleep_timer` y
  `player_sleep_timer_extend`; `appearance_get` devuelve toda la personalización.
- Plan de nuevas funciones de controles de vídeo en `docs/STONE-VIDEO-CONTROLES-PLAN.md`.
- Ajustes > Sistema > Modo API (agentes de IA): servidor MCP opcional, apagado por defecto, con
  token Bearer, solo loopback salvo que se permita la red local; herramientas de reproducción,
  biblioteca, listas, etiquetas (con confirmación en pantalla), tema, acento, idioma y modo de audio.
- Biblioteca: mantener pulsado selecciona (canciones, vídeos y shorts) con "Seleccionar todos",
  lápiz para editar etiquetas y acciones Agregar a, Reproducir a continuación, Compartir y Borrar.
- Vídeo: mantener pulsado reproduce a 2.0X mientras se mantiene el dedo.
- Editores de etiquetas a pantalla completa: sugerencia desde el nombre del archivo, portada al tocar,
  ruta del archivo; en vídeo además duración, tamaño y "Más detalles".
- Ajustes: "Salida de audio" y "Notificaciones" quedan juntos en Reproducción.
- Modo Dormilón: volumen máximo al 10 % (-20 dB) para escuchar en la cama sin molestar.
- Editores de etiquetas: escriben en el archivo original (MP3, FLAC, M4A, MP4) con portada,
  y Android vuelve a indexarlo para que otros reproductores vean el cambio.
- Vídeos: pestañas Shorts (< 1:30) y Películas (> 1 h); controles nuevos (barra superior con
  velocidad y ⋮, acciones, progreso y transporte; botón de rotar) y menú ⋮ de vídeo con
  escala, modo de reproducción, subtítulos y pista de audio (panel lateral en horizontal).
- Audio horizontal: disco de vinilo que gira; girarlo con el dedo avanza o retrocede la canción.
- La Fila y el menú ⋮ toman el color de la portada de la canción.
- Carpetas: encabezado con número de carpetas y botón para añadir carpeta.
- Sonido: offload real al DSP en modo Ahorro, salida en coma flotante para PCM de alta resolución,
  la salida sigue siempre la ruta activa (auriculares/Bluetooth/USB) y los diagnósticos de audio ya
  no se ejecutan en las versiones optimizadas.
- Biblioteca: escaneo de todo el dispositivo con el índice multimedia de Android (permiso pedido en
  el primer inicio y en Ajustes > Escanear todo el dispositivo). Las carpetas elegidas siguen igual.
- Papelera: eliminar para siempre una canción o vaciar la papelera (Android confirma el borrado de
  archivos del índice multimedia).
- Editor de vídeo: escritura MP4 en streaming en carpetas SAF y archivos locales, sin límite de
  64 MB; corrige los offsets `stco/co64` cuando `moov` va antes de `mdat`; añade álbum y etiquetas.
- Reportar un error: al agitar el teléfono se adjunta automáticamente una captura de la pantalla
  actual, con miniatura y botón para quitarla; descripción de hasta 2000 caracteres.
- Diseño: temas Medianoche y AMOLED (negro puro), textura sutil de fondo.
- Correcciones: gesto de volumen en vídeo, modo inmersivo que quedaba con barras visibles, menú de
  opciones a media pantalla en horizontal, ⋮ junto a los auriculares en vídeo a pantalla completa,
  sin "Ventana flotante" al reproducir solo audio. Se retira "Diseño horizontal" de Ajustes.

# Stone 1.3.3

- La biblioteca ya no se actualiza mediante comprobaciones recurrentes.
- El escaneo automático ocurre al abrir o volver a la aplicación, como máximo una vez cada 15 minutos.
- El botón de escaneo manual fuerza la actualización.
- Se añade una política Kotlin reutilizable para coordinar actualizaciones nativas sin tareas en segundo plano.
