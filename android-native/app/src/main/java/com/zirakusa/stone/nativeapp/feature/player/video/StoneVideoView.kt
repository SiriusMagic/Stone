package com.zirakusa.stone.nativeapp.feature.player.video

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.playback.engine.VideoSize
import java.lang.ref.WeakReference

/**
 * Donde el motor pinta el video: una `SurfaceView` (el decodificador del teléfono escribe directo en ella) que se
 * ajusta al tamaño del video según [resizeMode]: entero con bandas, recortado para llenar, o estirado.
 */
class StoneVideoView(context: Context) : FrameLayout(context) {
    private var surfaceView = SurfaceView(context)
    private var size = VideoSize.UNKNOWN

    var resizeMode: Int = RESIZE_MODE_FIT
        set(value) { if (field != value) { field = value; requestLayout() } }

    var player: StonePlayer? = null
        set(value) {
            if (field === value) return
            field?.let { old -> old.removeListener(listener); if (owner?.get() === this) old.setVideoSurface(null) }
            field = value
            value?.addListener(listener)
            size = value?.videoSize ?: VideoSize.UNKNOWN
            attach()
            requestLayout()
        }

    private val listener = object : StonePlayer.Listener {
        override fun onVideoSizeChanged(size: VideoSize) { this@StoneVideoView.size = size; requestLayout() }
        override fun onVideoSurfaceSpent() { renewSurface() }
    }

    init {
        setBackgroundColor(Color.BLACK)
        mount()
    }

    /** Otra superficie: en la que pintó el motor un `.mmpt5`, Android no deja entrar a un decodificador del teléfono. */
    private fun renewSurface() {
        if (owner?.get() !== this) return
        removeView(surfaceView)
        surfaceView = SurfaceView(context)
        mount()
    }

    private fun mount() {
        addView(surfaceView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = attach()
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = attach()
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                if (owner?.get() === this@StoneVideoView) { player?.setVideoSurface(null); owner = null }
            }
        })
    }

    /** La última vista que se muestra es la que recibe el video (por ejemplo, al pasar a pantalla completa). */
    private fun attach() {
        val surface = surfaceView.holder.surface?.takeIf { it.isValid } ?: return
        val target = player ?: return
        owner = WeakReference(this)
        target.setVideoSurface(surface)
    }

    override fun onDetachedFromWindow() {
        player = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = measuredWidth
        val height = measuredHeight
        if (width == 0 || height == 0 || size.width <= 0 || size.height <= 0) return
        val (w, h) = fitted(width, height, size.width, size.height, resizeMode)
        surfaceView.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = surfaceView.measuredWidth
        val h = surfaceView.measuredHeight
        val x = (right - left - w) / 2
        val y = (bottom - top - h) / 2
        surfaceView.layout(x, y, x + w, y + h)
    }

    companion object {
        /** Entero, con bandas negras. */
        const val RESIZE_MODE_FIT = 0
        /** Estirado a todo el espacio. */
        const val RESIZE_MODE_FILL = 3
        /** Llena el espacio y recorta lo que sobra, sin deformar. */
        const val RESIZE_MODE_ZOOM = 4
        /** Entero, con bandas, como si el video fuera 16:9 (o 4:3) aunque venga con otra forma. */
        const val RESIZE_MODE_16_9 = 5
        const val RESIZE_MODE_4_3 = 6

        private var owner: WeakReference<StoneVideoView>? = null

        /** Tamaño de la imagen dentro de [width]×[height] (puro, para las pruebas). */
        fun fitted(width: Int, height: Int, videoWidth: Int, videoHeight: Int, mode: Int): Pair<Int, Int> {
            if (mode == RESIZE_MODE_FILL || videoWidth <= 0 || videoHeight <= 0) return width to height
            val video = when (mode) {
                RESIZE_MODE_16_9 -> 16f / 9f
                RESIZE_MODE_4_3 -> 4f / 3f
                else -> videoWidth.toFloat() / videoHeight
            }
            val view = width.toFloat() / height
            val wider = video > view
            val byWidth = (mode != RESIZE_MODE_ZOOM) == wider
            return if (byWidth) width to (width / video).toInt() else (height * video).toInt() to height
        }
    }
}
