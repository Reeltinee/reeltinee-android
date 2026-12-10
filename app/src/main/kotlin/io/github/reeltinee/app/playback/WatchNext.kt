package io.github.reeltinee.app.playback

import android.annotation.SuppressLint
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import io.github.reeltinee.app.MainActivity
import io.github.reeltinee.app.api.ReeltineeClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** A film or episode as Google TV's "Continue watching" row shows it. */
data class Watching(
    val ref: String,
    val title: String,
    val subtitle: String?,
    val image: String?,
    val episode: Boolean,
    val positionMs: Long,
    val durationMs: Long,
)

/**
 * Keeps Google TV's Continue watching row (Watch Next) in step with what the viewer
 * stopped part-way through: added or moved to the front when a play stops, gone once
 * it's finished. Selecting it opens the app's player where it stopped.
 */
object WatchNext {
    const val SCHEME = "reeltinee"

    /** Under a minute in, or within the last 5%: not worth offering. */
    fun worthKeeping(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= 60_000 && (durationMs <= 0 || positionMs < durationMs * 0.95)

    fun deepLink(w: Watching): Uri = Uri.Builder().scheme(SCHEME).authority("play")
        .appendQueryParameter("ref", w.ref)
        .appendQueryParameter("t", w.positionMs.toString())
        .appendQueryParameter("title", w.title)
        .apply {
            w.subtitle?.let { appendQueryParameter("subtitle", it) }
            w.image?.let { appendQueryParameter("image", it) }
            if (w.episode) appendQueryParameter("episode", "1")
        }
        .build()

    /** Signed out, or another server: what this TV watched goes from the home screen too. */
    @SuppressLint("RestrictedApi")
    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock { clearLocked(context) }
    }

    @SuppressLint("RestrictedApi")
    private fun clearLocked(context: Context) {
        runCatching {
            context.contentResolver.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, WatchNextProgram.PROJECTION, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(WatchNextProgram.fromCursor(c).id), null, null)
                }
            }
            PosterProvider.dir(context).listFiles()?.forEach { it.delete() }
        }.onFailure { Log.w(TAG, "Continue watching not cleared", it) }
    }

    @SuppressLint("RestrictedApi")
    /**
     * Adds or moves [w] on the row, or takes it off when it's finished. [wanted] is asked once no
     * clear is running: a play saved as the session was lost mustn't come back after the clear.
     */
    suspend fun update(context: Context, client: ReeltineeClient, w: Watching, wanted: () -> Boolean = { true }) = withContext(Dispatchers.IO) {
        lock.withLock { if (wanted()) updateLocked(context, client, w) }
    }

    @SuppressLint("RestrictedApi")
    private fun updateLocked(context: Context, client: ReeltineeClient, w: Watching) {
        runCatching {
            val existing = find(context, w.ref)
            if (!worthKeeping(w.positionMs, w.durationMs)) {
                existing?.let { context.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(it), null, null) }
                return@runCatching
            }
            val intent = Intent(Intent.ACTION_VIEW, deepLink(w)).setClass(context, MainActivity::class.java)
            val program = WatchNextProgram.Builder()
                .setType(if (w.episode) TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE else TvContractCompat.PreviewPrograms.TYPE_MOVIE)
                .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
                .setTitle(w.subtitle ?: w.title)
                .apply { if (w.subtitle != null) setEpisodeTitle(w.title) }
                .setLastPlaybackPositionMillis(w.positionMs.toInt())
                .setDurationMillis(w.durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                .setInternalProviderId(w.ref)
                .setIntent(intent)
                .apply {
                    poster(context, client, w.image)?.let {
                        setPosterArtUri(it)
                        setPosterArtAspectRatio(
                            if (w.episode) TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9 else TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3,
                        )
                    }
                }
                .build()
            if (existing != null) {
                context.contentResolver.update(TvContractCompat.buildWatchNextProgramUri(existing), program.toContentValues(), null, null)
                Log.i(TAG, "Continue watching: updated ${w.ref}")
            } else {
                val uri = context.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, program.toContentValues())
                Log.i(TAG, "Continue watching: added ${w.ref} as $uri")
            }
        }.onFailure { Log.w(TAG, "Continue watching not updated", it) }
    }

    /** One change to the row at a time: an update can't land between a clear's reads and deletes. */
    private val lock = Mutex()
    private const val TAG = "ReeltineeWatchNext"
    private const val MAX_POSTER_BYTES = 10L shl 20
    /** Posters kept: the row holds far fewer, so older ones (titles finished or gone) go. */
    internal const val MAX_POSTERS = 48

    /** Deletes all but the [MAX_POSTERS] newest posters in [dir] (never [keep]), and any half-written one. */
    internal fun prunePosters(dir: File, keep: File) {
        val files = dir.listFiles().orEmpty()
        files.filter { it.name.endsWith(".part") }.forEach { it.delete() }
        files.filter { it.name.endsWith(".img") && it != keep }
            .sortedByDescending { it.lastModified() }
            .drop(MAX_POSTERS - 1)
            .forEach { it.delete() }
    }

    /** The row's entry this app made for [ref], if any (an app sees only its own). */
    @SuppressLint("RestrictedApi")
    private fun find(context: Context, ref: String): Long? {
        context.contentResolver.query(TvContractCompat.WatchNextPrograms.CONTENT_URI, WatchNextProgram.PROJECTION, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val p = WatchNextProgram.fromCursor(c)
                if (p.internalProviderId == ref) return p.id
            }
        }
        return null
    }

    /** The poster, fetched with the app's token and kept where the launcher can read it. */
    private fun poster(context: Context, client: ReeltineeClient, path: String?): Uri? {
        if (path.isNullOrEmpty()) return null
        val name = MessageDigest.getInstance("SHA-256").digest(client.url(path).toByteArray()).joinToString("") { "%02x".format(it) }.take(32) + ".img"
        val file = File(PosterProvider.dir(context), name)
        if (!file.exists()) {
            client.http.newCall(Request.Builder().url(client.url(path)).build()).execute().use { res ->
                // Artwork only, and not too much of it: the path can come from a launcher
                // intent any app may send, and the cache is readable by the launcher, so
                // an API answer fetched with the token never lands there.
                if (!res.isSuccessful) return null
                if (res.body.contentType()?.type != "image") return null
                if (res.body.contentLength() > MAX_POSTER_BYTES) return null
                val bytes = res.body.source().let { src ->
                    if (src.request(MAX_POSTER_BYTES + 1)) return null
                    src.buffer.readByteArray()
                }
                // Whole or not at all: the launcher may read the name while it is written.
                val part = File(file.parentFile, "$name.part")
                part.writeBytes(bytes)
                if (!part.renameTo(file)) {
                    part.delete()
                    return null
                }
            }
            prunePosters(PosterProvider.dir(context), keep = file)
        }
        return Uri.Builder().scheme("content").authority(PosterProvider.authority(context)).appendPath(name).build()
    }
}

/**
 * Hands the launcher the posters of Continue watching: artwork only, from the app's
 * own cache, by a hashed name.
 */
class PosterProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val name = uri.lastPathSegment ?: return null
        if (!NAME.matches(name)) return null
        val file = File(dir(context!!), name)
        if (!file.exists()) return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/*"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        private val NAME = Regex("[0-9a-f]{32}\\.img")
        fun authority(context: Context) = "${context.packageName}.posters"
        // posters-v2: only image responses. The old cache could hold
        // anything an intent named, so it goes on first use.
        fun dir(context: Context): File {
            File(context.cacheDir, "posters").takeIf { it.exists() }?.deleteRecursively()
            return File(context.cacheDir, "posters-v2").apply { mkdirs() }
        }
    }
}
