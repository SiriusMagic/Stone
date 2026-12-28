package com.zirakusa.stone.nativeapp.playback.together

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
import java.io.InputStream

/** Lo que llega de los otros teléfonos; siempre en el hilo principal. */
interface AirEvents {
    fun found(who: TogetherFound)
    fun gone(id: String)
    /** Se está conectando: hay que comparar el código antes de [Air.accept]. */
    fun asks(request: TogetherRequest)
    fun connected(id: String)
    /** Se cortó, o no llegó a conectarse. */
    fun closed(id: String)
    fun bytes(id: String, data: ByteArray)
    /** Empieza a llegar una canción; quien la recibe cierra [input]. */
    fun stream(id: String, transfer: Long, input: InputStream)
    fun failed()
}

/** La conexión entre teléfonos. Las pruebas usan una de mentira. */
interface Air {
    fun advertise(name: String)
    fun stopAdvertising()
    fun search()
    fun join(name: String, id: String)
    fun accept(id: String)
    fun reject(id: String)
    fun send(id: String, data: ByteArray)
    /** Envía [input] entero. [announce] recibe el número del envío antes de que salga nada. */
    fun stream(id: String, input: InputStream, announce: (Long) -> Unit)
    fun cancel(transfer: Long)
    fun stop()
}

/** Nearby Connections: Wi-Fi o Bluetooth directo entre los teléfonos, cifrado y sin internet. */
internal class NearbyAir(context: Context, events: AirEvents) : Air {
    // Tras [stop], los avisos que lleguen tarde son de un grupo que ya no existe.
    private var alive: AirEvents? = events
    private val client = Nearby.getConnectionsClient(context.applicationContext)

    override fun advertise(name: String) {
        client.startAdvertising(name, SERVICE, life, AdvertisingOptions.Builder().setStrategy(SHAPE).build())
            .addOnFailureListener { alive?.failed() }
    }
    override fun stopAdvertising() = client.stopAdvertising()

    override fun search() {
        client.startDiscovery(SERVICE, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
                if (info.serviceId == SERVICE) alive?.found(TogetherFound(id, tidy(info.endpointName)))
            }
            override fun onEndpointLost(id: String) { alive?.gone(id) }
        }, DiscoveryOptions.Builder().setStrategy(SHAPE).build()).addOnFailureListener { alive?.failed() }
    }

    override fun join(name: String, id: String) {
        // Buscar mientras se está conectado llena la radio de ruido y estropea la hora común.
        client.stopDiscovery()
        client.requestConnection(name, id, life, ConnectionOptions.Builder().build()).addOnFailureListener { alive?.closed(id) }
    }

    override fun accept(id: String) { client.acceptConnection(id, data).addOnFailureListener { alive?.closed(id) } }
    override fun reject(id: String) { client.rejectConnection(id) }
    override fun send(id: String, data: ByteArray) { client.sendPayload(id, Payload.fromBytes(data)) }
    override fun stream(id: String, input: InputStream, announce: (Long) -> Unit) {
        val payload = Payload.fromStream(input)
        announce(payload.id)
        client.sendPayload(id, payload)
    }
    override fun cancel(transfer: Long) { client.cancelPayload(transfer) }
    override fun stop() { client.stopAdvertising(); client.stopDiscovery(); client.stopAllEndpoints(); alive = null }

    private val life = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            alive?.asks(TogetherRequest(id, tidy(info.endpointName), info.authenticationDigits))
        }
        override fun onConnectionResult(id: String, r: ConnectionResolution) {
            if (r.status.isSuccess) alive?.connected(id) else alive?.closed(id)
        }
        override fun onDisconnected(id: String) { alive?.closed(id) }
    }

    private val data = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, p: Payload) {
            when (p.type) {
                Payload.Type.BYTES -> p.asBytes()?.let { alive?.bytes(id, it) }
                Payload.Type.STREAM -> {
                    val input = p.asStream()?.asInputStream() ?: return
                    alive?.stream(id, p.id, input) ?: input.close()
                }
                // Un archivo suelto acabaría en Descargas: nadie lo pide así.
                else -> client.cancelPayload(p.id)
            }
        }
        override fun onPayloadTransferUpdate(id: String, u: PayloadTransferUpdate) = Unit
    }

    companion object {
        private const val SERVICE = "com.zirakusa.stone.juntos.v1"
        private val SHAPE = Strategy.P2P_STAR
        /** El nombre lo pone el otro teléfono: sin caracteres raros y corto. */
        fun tidy(s: String) = s.filter { !it.isISOControl() && it.category != CharCategory.FORMAT }.trim().take(32).ifEmpty { "?" }
    }
}
