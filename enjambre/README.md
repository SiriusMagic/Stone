# Stone Enjambre

Varios teléfonos en fila sobre la mesa se convierten en uno solo: cada uno toca un instrumento de la misma canción y un pez nada de una pantalla a la siguiente. Sin internet, sin cuentas y sin servidor. Es un primer prototipo para probar.

## Cómo se prueba

1. Instala la app en dos teléfonos o más (hasta ocho) y enciende Bluetooth y Wi-Fi. En Android 12 o anterior, también la ubicación.
2. En uno, **Crear enjambre**: ese es el capitán. En los demás, **Unirme a uno** y elige al capitán.
3. El capitán compara el código de las dos pantallas y pulsa **Dejar entrar**.
4. Pon los teléfonos en fila y, con las flechas, ordena la lista como están en la mesa.
5. **Tocar**. Toca el agua en cualquier teléfono y el pez irá a comer allí.
6. Si un altavoz suena antes o después que los otros, para la música, pulsa **Clic de prueba** en el capitán y mueve en ese teléfono el **Ajuste de este altavoz** hasta oír un solo clic.

Si se apaga un teléfono, los demás se reparten sus instrumentos. Si se apaga el capitán, los otros siguen solos hasta tres minutos.

## Cómo está hecho

Por la red no viaja sonido ni imagen, solo la hora y las órdenes: todo lo que suena y se mueve es una función de la hora del capitán.

| Dónde | Qué |
|---|---|
| `motor/src/reloj.rs` | La hora del capitán vista desde otro teléfono (se queda con los mensajes más rápidos) |
| `motor/src/grupo.rs` | Reglas del grupo: quién entra, orden de la mesa, qué pasa si alguien se va |
| `motor/src/mensaje.rs` | El formato de los mensajes; lo que no cuadra se tira |
| `motor/src/musica.rs` | Las canciones y los instrumentos |
| `motor/src/altavoz.rs` | Mantiene cada altavoz pegado a la hora |
| `motor/src/pez.rs` | El pez y su cardumen |
| `app/…/Motor.kt` | El puente con el motor en Rust |
| `app/…/Cerca.kt` | Nearby Connections (Wi-Fi o Bluetooth directo, cifrado) |
| `app/…/Sonido.kt` | El altavoz, con la hora de salida que da Android |
| `app/…/Enjambre.kt`, `Pantallas.kt`, `Tanque.kt` | Une las piezas, los mandos y el dibujo |

## Qué está probado y qué no

- **En el PC**, con teléfonos simulados (relojes distintos y red irregular): los relojes se separaron como mucho 2,7 ms con retrasos de Wi-Fi y 10,7 ms con los de Bluetooth. Es la simulación, no una medida en teléfonos.
- **En un emulador** (Android 11): la app con un solo teléfono, y tres motores unidos en una misma pantalla.
- **Falta en teléfonos reales**: la conexión cercana, y cuánto se separan de verdad los altavoces. Un altavoz o auriculares Bluetooth llegan tarde y necesitan el ajuste.

## Permisos y privacidad

Solo los de dispositivos cercanos (en Android 12 o anterior, Android exige además el de ubicación; la app no la usa). Sin permiso de internet ni de micrófono. No guarda nada salvo el ajuste del altavoz. Al salir de la app, el teléfono deja la mesa y apaga la conexión.

## Música

«Canon» es el Canon en re de Johann Pachelbel (dominio público) con arreglo propio. «Marea» es propia. Los sonidos los genera el motor: no hay grabaciones.
