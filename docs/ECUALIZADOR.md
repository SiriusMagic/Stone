# Preajustes del ecualizador de Stone (desde 1.9.0)

Valores propios de Stone, diseñados para su ecualizador de 10 bandas del motor (`android-native/motor/src/dsp.rs`): bandas en 31, 62,
125, 250 y 500 Hz y 1, 2, 4, 8 y 16 kHz; cada paso de la pantalla vale 1,2 dB (±10 = ±12 dB); filtros de pico de
aproximadamente una octava. Los valores viven en un solo sitio, `android-native/core/src/main/kotlin/com/zirakusa/stone/core/EqualizerPresets.kt`, y los usan la pantalla,
«Según el género» y la herramienta `equalizer_set_preset`. Sustituyen por completo a los de versiones anteriores.

Reglas (las comprueba `EqualizerPresetsTest`):

- **Suaves**: ninguna banda pasa de +6 (+7,2 dB) ni baja de −3, para que el limitador casi no actúe y las voces
  suenen naturales.
- **Sin saltos**: dos bandas vecinas difieren como mucho 3 pasos.
- **31 Hz nunca por encima de 62 Hz**: altavoces de teléfono y casi todos los auriculares no mueven aire a 31 Hz;
  subirlo solo gasta margen. El peso de los graves va a 62–125 Hz.
- Ninguna curva repite a otra.

| Preajuste | 31 | 62 | 125 | 250 | 500 | 1k | 2k | 4k | 8k | 16k | Por qué |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Normal | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 | El archivo tal cual. |
| Aumento de graves | 4 | 6 | 5 | 3 | 1 | 0 | 0 | 0 | 0 | 0 | Cuerpo bajo 125 Hz centrado en el bombo y el bajo (62 Hz); limpio arriba. |
| Aumento de voz | −3 | −2 | −1 | 0 | 1 | 3 | 4 | 3 | 1 | 0 | Menos retumbe, presencia en 1–4 kHz (consonantes), sin siseo. |
| Aumento de agudos | 0 | 0 | 0 | 0 | −1 | 0 | 1 | 3 | 4 | 4 | «Aire» desde 2 kHz; 500 Hz un poco abajo para que no suene delgado. |
| Pop | 1 | 2 | 1 | 0 | −1 | 1 | 2 | 2 | 1 | 1 | Graves ligeros, voz adelante, un poco menos de barro en 500 Hz. |
| HipHop | 5 | 6 | 3 | 0 | −2 | −1 | 1 | 2 | 1 | 1 | Sub y bombo primero; medios graves recortados para que el rap se entienda. |
| Rock | 3 | 4 | 2 | −1 | −2 | 0 | 2 | 3 | 3 | 2 | Pegada en 62 Hz, menos «caja» en 250–500 Hz, mordida de guitarra en 2–8 kHz. |
| Electrónica | 5 | 6 | 3 | 0 | −1 | −1 | 0 | 2 | 4 | 4 | Graves profundos y brillo arriba; el medio casi plano. |
| Heavy metal | 2 | 4 | 2 | −1 | −3 | 0 | 3 | 4 | 2 | 1 | Bajo apretado (62, no 31), hueco más hondo en 500 Hz, crujido en 2–4 kHz. |
| R&B | 4 | 5 | 4 | 1 | −1 | 0 | 1 | 1 | 2 | 2 | Graves cálidos y redondos; agudos suaves. |
| Folk | −1 | 0 | 1 | 2 | 1 | 1 | 2 | 2 | 1 | 1 | Poco sub, madera de la guitarra en 250 Hz, púa y voz en 2–4 kHz. |
| Baile | 4 | 5 | 3 | 0 | −1 | 0 | 1 | 2 | 3 | 2 | Bombo en 62 Hz, platillos abiertos en 8 kHz, medio estable. |
| Jazz | 2 | 2 | 1 | 1 | 0 | −1 | 0 | 1 | 2 | 3 | Contrabajo algo más cálido, escobillas y platos con aire, 1 kHz relajado. |
| Clásico | 1 | 1 | 1 | 0 | 0 | 0 | 0 | 1 | 1 | 2 | Casi plano: un toque de sala y de aire, nunca medios empujados. |
| Latín | 3 | 4 | 2 | 0 | −1 | 0 | 2 | 2 | 2 | 1 | Bajo y percusión en 62 Hz, metales y güiro brillantes en 2–8 kHz. |

Quien ya tenía un preajuste elegido conserva sus barras guardadas hasta que toque otro preajuste: Stone no reescribe
los valores de la persona. Probado con pruebas unitarias; la escucha en un teléfono real está pendiente.
