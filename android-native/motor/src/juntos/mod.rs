//! «Escuchar juntos»: varios teléfonos cercanos oyen la misma música a la vez.
//!
//! El anfitrión reproduce como siempre y va diciendo por dónde va; cada invitado tiene su copia temporal de la canción y
//! la toca pegada a la hora del anfitrión. Aquí no hay red ni Android: [`grupo`] recibe conexiones y bytes y devuelve
//! lo que hay que enviar y hacer.
pub mod grupo;
pub mod mensaje;
pub mod puente;
pub mod reloj;
pub mod seguidor;
