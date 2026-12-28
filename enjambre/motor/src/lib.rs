//! El motor de Stone Enjambre. Todo lo que varios teléfonos tienen que hacer *a la vez* se calcula aquí a partir de una
//! sola cosa: la hora del capitán. La nota que suena y el lugar del pez son funciones de esa hora, así que por la red
//! solo viajan el reloj y las órdenes, nunca el sonido ni la imagen.
pub mod altavoz;
pub mod grupo;
pub mod mensaje;
pub mod musica;
pub mod pez;
mod puente;
pub mod reloj;
