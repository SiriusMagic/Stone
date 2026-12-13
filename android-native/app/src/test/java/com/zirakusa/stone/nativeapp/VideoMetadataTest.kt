package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.tags.VideoContainer
import com.zirakusa.stone.nativeapp.data.library.tags.VideoMetadataDraft
import com.zirakusa.stone.nativeapp.data.library.tags.VideoMetadataStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoMetadataTest {
    @Test fun videoMetadataRoundTripAppliesOnlyToVideoSongs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = "content://video/${System.nanoTime()}.mkv"
        val store = VideoMetadataStore(context)
        store.save(uri, VideoMetadataDraft(title = "Título interno", author = "Creador",
            description = "Comentario", thumbnailUri = "file:///private/cover.jpg"), false)

        val video = Song(uri, "archivo", "Stone", "", "Videos", 10, 1, 1, isVideo = true)
        val audio = video.copy(isVideo = false)
        assertEquals("Título interno", store.applyToSong(video).title)
        assertEquals("Creador", store.applyToSong(video).artist)
        assertEquals("file:///private/cover.jpg", store.applyToSong(video).artworkUri)
        assertEquals("archivo", store.applyToSong(audio).title)
        assertEquals("Comentario", store.read(uri)?.draft?.description)
    }

    @Test fun onlyMmpt5IsAVideoContainerOfStone() {
        assertEquals(VideoContainer.MMPT5, VideoContainer.fromUri("content://x/movie.mmpt5"))
        assertEquals(VideoContainer.MMPT5, VideoContainer.fromUri("content://x/document/primary%3AMovies%2Fclip.MMPT5"))
        assertEquals(VideoContainer.OTHER, VideoContainer.fromUri("content://x/movie.mp4"))
        assertEquals(VideoContainer.OTHER, VideoContainer.fromUri("content://x/movie.mkv"))
    }
}
