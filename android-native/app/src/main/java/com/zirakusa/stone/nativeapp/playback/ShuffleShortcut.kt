package com.zirakusa.stone.nativeapp.playback

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.provider.MediaStore
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R

/**
 * «Mezclar todo» in the launcher's long-press menu on Stone's icon: Android's own «play from search» order with an
 * empty query, which [ExternalOpen] already turns into every song shuffled. Same as `player_shuffle_all`.
 */
object ShuffleShortcut {
    const val ID = "shuffle_all"
    private const val EXTRA = "com.zirakusa.stone.shortcut"

    fun intent(context: Context): Intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .setClass(context, MainActivity::class.java).putExtra(SearchManager.QUERY, "").putExtra(EXTRA, ID)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Tells the launcher the shortcut was used (it ranks shortcuts by use). */
    fun reportIfUsed(context: Context, intent: Intent?) {
        if (intent?.getStringExtra(EXTRA) != ID) return
        runCatching { context.getSystemService(ShortcutManager::class.java)?.reportShortcutUsed(ID) }
    }

    /** Publishes (or refreshes, after a language change) the shortcut. Never fails the caller. */
    fun publish(context: Context) {
        runCatching {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return
            val shortcut = ShortcutInfo.Builder(context, ID)
                .setShortLabel(context.words.getString(R.string.shortcut_shuffle_all))
                .setIcon(Icon.createWithResource(context, R.drawable.ic_shortcut_shuffle))
                .setIntent(intent(context)).build()
            manager.dynamicShortcuts = listOf(shortcut)
        }
    }
}
