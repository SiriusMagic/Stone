# Pendiente (Stone)

Una línea por idea. Nada de esto está hecho.

- Visualizador: posible sin permiso de micrófono midiendo por bandas el sonido que ya decodifica el motor Rust (en `render`), con JNI y un dibujo en el reproductor; queda fuera de 1.9.0 por tamaño (motor + JNI + sondeo en el hilo del motor + interfaz).
- Ventana flotante de video (PiP): Stone la quitó a propósito en 1.7.31 y una prueba (`NoPictureInPictureTest`) lo vigila; volver a ponerla es decisión del dueño.
- Radio: no se añade (decisión del dueño).
- Pantalla de ahorro de energía con mandos grandes (deslizar para salir).
- Aviso al conectar audífonos (notificación con «Reproducir»).
- Nombre del dispositivo de salida en la cabecera del ecualizador.
- Ganancia de entrada anti-saturación ligada al mayor realce del ecualizador.
- Herramienta MCP de tono de llamada (`player_set_ringtone`) y recorte con forma de onda.
- Tiempo total escuchado (horas, música y video) en estadísticas.
- Copia automática al reinstalar (hoy la copia es manual, a un archivo que elige la persona).
- Pasar música por Wi‑Fi desde otro equipo: exige abrir un puerto local, algo que la arquitectura evita; decidirlo antes.
- Widget 3×2 y widget redimensionable con portada grande (hoy: 4×2 y 4×1).
- «No repetir» como «parar al terminar la canción» (en la especificación, sin confirmar).
- Borrar una canción con su video musical asociado avisando antes (regla del video musical; en la especificación, sin confirmar).
- Comprobar «Escuchar juntos» (2.2.0) con dos o tres teléfonos reales: conexión, sincronía a oído, altavoces Bluetooth y pantalla apagada.
- Comprobar en teléfonos reales «Igualar el volumen» (2.1.0) y el guardado de etiquetas en WAV, AAC y Opus.
- Comprobar la 2.0.0 en teléfonos reales: qué formatos decodifica cada uno, sincronía de video y cortes entre canciones.
- Editar artista del álbum, año y pista (Stone Lite lo tenía; Stone edita título, artista, álbum, género, idioma, portada y letra).
- Escribir etiquetas dentro de los videos.
- Igualar el volumen por álbum, para respetar los discos pensados con partes suaves.
- Elegir pista de sonido y subtítulos en los videos.
