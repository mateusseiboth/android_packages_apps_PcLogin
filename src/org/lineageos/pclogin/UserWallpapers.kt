package org.lineageos.pclogin

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Log
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer

/** A user's wallpaper, decoded for the screen. */
class UserWallpaper(val userId: Int, val bitmap: Bitmap)

/**
 * The lock screen wallpaper of another user, read as the system keeps it (the cropped image of an
 * image wallpaper), decoded no larger than the screen. Blocks; call off the main thread.
 *
 * Product choice (owner, 2026-12): picking a card shows that person's lock screen wallpaper
 * behind the login screen. It is the picture the person already chose to show on a public
 * screen, their lock screen. Live wallpapers and missing files keep the login's.
 */
class UserWallpapers(private val context: Context) {

    private val wallpapers = context.getSystemService(WallpaperManager::class.java)

    fun load(userId: Int): UserWallpaper? = try {
        wallpapers.getWallpaperFile(readLockScreenSource(userId), userId)
            ?.use { file -> FileInputStream(file.fileDescriptor).use { it.readBytes() } }
            ?.let { decode(it) }
            ?.let { UserWallpaper(userId, it) }
    } catch (e: IOException) {
        Log.w(TAG, "No wallpaper for user $userId", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "No wallpaper for user $userId", e)
        null
    }

    /**
     * Which wallpaper the user's lock screen shows, by the system's rule: the lock wallpaper when
     * the user set one (a positive id), else the home wallpaper, which then shows there too.
     */
    private fun readLockScreenSource(userId: Int): Int =
        LOCK_SOURCES.getValue(wallpapers.getWallpaperIdForUser(WallpaperManager.FLAG_LOCK, userId) > 0)

    /** Decodes [bytes] sampled down to the screen: never a full 4K picture per user in memory. */
    private fun decode(bytes: ByteArray): Bitmap {
        val screen = context.resources.displayMetrics
        val width = screen.widthPixels.coerceAtLeast(1)
        val height = screen.heightPixels.coerceAtLeast(1)
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            // The largest power of two that keeps the picture at least as big as the screen.
            val sample = minOf(info.size.width / width, info.size.height / height).coerceAtLeast(1)
            decoder.setTargetSampleSize(Integer.highestOneBit(sample))
        }
    }

    private companion object {
        const val TAG = "PcLogin"

        /** A live wallpaper has no file: getWallpaperFile returns null and the login's stays. */
        val LOCK_SOURCES = mapOf(true to WallpaperManager.FLAG_LOCK, false to WallpaperManager.FLAG_SYSTEM)
    }
}
