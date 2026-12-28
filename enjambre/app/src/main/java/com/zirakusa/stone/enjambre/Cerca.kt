package com.zirakusa.stone.enjambre

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy

/** Lo que pasa en el aire; todo llega en el hilo principal. */
interface Aire {
    fun aparece(quien: Encontrado)
    fun desaparece(id: String)
    /** Hay que comparar [Peticion.codigo] antes de [Cerca.acepta]. */
    fun pide(p: Peticion)
    fun conectado(id: String)
    /** Se cortó, o no llegó a conectarse. */
    fun fuera(id: String)
    fun llega(id: String, bytes: ByteArray)
    fun falla()
}

/** Los teléfonos de alrededor con Nearby Connections: Wi-Fi o Bluetooth directo, cifrado y sin internet. */
class Cerca(context: Context, aire: Aire) {
    // Tras [apaga], los avisos que lleguen tarde son de una mesa que ya no existe.
    private var vivo: Aire? = aire
    private val cliente = Nearby.getConnectionsClient(context.applicationContext)

    fun anuncia(nombre: String) {
        cliente.startAdvertising(nombre, SERVICIO, vida, AdvertisingOptions.Builder().setStrategy(FORMA).build())
            .addOnFailureListener { vivo?.falla() }
    }
    fun deja() = cliente.stopAdvertising()

    fun busca() {
        cliente.startDiscovery(SERVICIO, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
                if (info.serviceId == SERVICIO) vivo?.aparece(Encontrado(id, limpio(info.endpointName)))
            }
            override fun onEndpointLost(id: String) { vivo?.desaparece(id) }
        }, DiscoveryOptions.Builder().setStrategy(FORMA).build()).addOnFailureListener { vivo?.falla() }
    }

    fun entra(nombre: String, id: String) {
        // Buscar mientras se está conectado llena la radio de ruido y estropea la hora común.
        cliente.stopDiscovery()
        cliente.requestConnection(nombre, id, vida, ConnectionOptions.Builder().build()).addOnFailureListener { vivo?.fuera(id) }
    }

    fun acepta(id: String) { cliente.acceptConnection(id, datos).addOnFailureListener { vivo?.fuera(id) } }
    fun rechaza(id: String) { cliente.rejectConnection(id) }

    fun manda(id: String, bytes: ByteArray) { cliente.sendPayload(id, Payload.fromBytes(bytes)) }

    fun apaga() { cliente.stopAdvertising(); cliente.stopDiscovery(); cliente.stopAllEndpoints(); vivo = null }

    private val vida = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            vivo?.pide(Peticion(id, limpio(info.endpointName), info.authenticationDigits))
        }
        override fun onConnectionResult(id: String, r: ConnectionResolution) { if (r.status.isSuccess) vivo?.conectado(id) else vivo?.fuera(id) }
        override fun onDisconnected(id: String) { vivo?.fuera(id) }
    }

    private val datos = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            // Solo mensajes cortos: un archivo o un audio no pintan nada aquí.
            if (p.type == Payload.Type.BYTES) p.asBytes()?.let { vivo?.llega(id, it) } else cliente.cancelPayload(p.id)
        }
        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) = Unit
    }

    companion object {
        private const val SERVICIO = "com.zirakusa.stone.enjambre.v1"
        private val FORMA = Strategy.P2P_STAR
        /** El nombre lo pone el otro teléfono: sin caracteres raros y corto. */
        fun limpio(s: String) = s.filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.trim().take(32).ifEmpty { "?" }
    }
}
