package io.github.reeltinee.app.playback

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.view.Display
import io.github.reeltinee.app.api.DeviceProfile

/** What this device's decoders and screen can do, read once at start. */
data class Capabilities(
    val mimes: Set<String>,
    val tenBitHevc: Boolean,
    val hdr10: Boolean,
    val hlg: Boolean,
    val maxHeight: Int,
)

/**
 * The play request's device profile for Media3 on this device: only codecs it
 * has a decoder for, HDR only when the screen shows it (otherwise the server
 * tone-maps), and the screen's height as the cap.
 */
object Profiles {
    /** What every Android TV and phone plays: the profile when the device's own can't be read. */
    val BASIC = Capabilities(setOf("video/avc"), tenBitHevc = false, hdr10 = false, hlg = false, maxHeight = 1080)

    /**
     * [read], or [BASIC] if it throws: an odd codec list or display on some box mustn't stop the
     * app (the read runs at start, where an exception would end it). The server converts the rest.
     */
    fun readOrBasic(read: () -> Capabilities): Capabilities = try {
        read()
    } catch (e: Exception) {
        android.util.Log.w("ReeltineeProfiles", "Device profile not read; asking for H.264 at 1080p", e)
        BASIC
    }

    fun from(c: Capabilities): DeviceProfile {
        val video = buildList {
            add(DeviceProfile.VideoSupport("h264"))
            if ("video/hevc" in c.mimes) {
                // HDR needs 10 bits; on an 8-bit decoder the server tone-maps.
                val hdr = if (!c.tenBitHevc) emptyList() else buildList { if (c.hdr10) add("hdr10"); if (c.hlg) add("hlg") }
                add(DeviceProfile.VideoSupport("hevc", if (c.tenBitHevc) 10 else 8, hdr.ifEmpty { null }))
            }
            if ("video/x-vnd.on2.vp9" in c.mimes) add(DeviceProfile.VideoSupport("vp9"))
            if ("video/av01" in c.mimes) add(DeviceProfile.VideoSupport("av1", 10))
            if ("video/mpeg2" in c.mimes) add(DeviceProfile.VideoSupport("mpeg2video"))
        }
        val audio = buildList {
            add(DeviceProfile.AudioSupport("aac", 6))
            add(DeviceProfile.AudioSupport("mp3", 2))
            if ("audio/opus" in c.mimes) add(DeviceProfile.AudioSupport("opus", 6))
            if ("audio/flac" in c.mimes) add(DeviceProfile.AudioSupport("flac", 8))
            if ("audio/ac3" in c.mimes) add(DeviceProfile.AudioSupport("ac3", 6))
            if ("audio/eac3" in c.mimes) add(DeviceProfile.AudioSupport("eac3", 8))
        }
        return DeviceProfile(
            name = "reeltinee-android (media3)",
            containers = listOf("mp4", "mkv", "webm", "ts", "hls"),
            video = video,
            audio = audio,
            maxHeight = c.maxHeight.takeIf { it > 0 },
        )
    }

    private val HEAVY = setOf("video/hevc", "video/av01", "video/x-vnd.on2.vp9")

    private fun hardware(info: android.media.MediaCodecInfo): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
        else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")

    /**
     * Whether the screen shows HDR10 or HLG now (what [read] offers the server). False when it
     * can't be read: the server then tone-maps, so the picture is SDR.
     */
    @Suppress("DEPRECATION")
    fun screenHdr(context: Context): Boolean = runCatching {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val types = display?.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        Display.HdrCapabilities.HDR_TYPE_HDR10 in types || Display.HdrCapabilities.HDR_TYPE_HLG in types
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun read(context: Context): Capabilities {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val mimes = mutableSetOf<String>()
        var tenBit = false
        for (info in list.codecInfos) {
            if (info.isEncoder) continue
            for (type in info.supportedTypes) {
                // Only hardware decoders count for the heavy codecs: a software HEVC or AV1
                // decoder can't keep up with a film on a TV box's CPU.
                if (type.lowercase() in HEAVY && !hardware(info)) continue
                mimes += type.lowercase()
                if (type.equals("video/hevc", ignoreCase = true)) {
                    val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull()
                    if (caps?.profileLevels?.any { it.profile == android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 } == true) {
                        tenBit = true
                    }
                }
            }
        }
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val hdrTypes = display?.hdrCapabilities?.supportedHdrTypes?.toSet().orEmpty()
        val height = display?.supportedModes?.maxOfOrNull { minOf(it.physicalHeight, it.physicalWidth) } ?: 1080
        return Capabilities(
            mimes = mimes,
            tenBitHevc = tenBit,
            hdr10 = Display.HdrCapabilities.HDR_TYPE_HDR10 in hdrTypes,
            hlg = Display.HdrCapabilities.HDR_TYPE_HLG in hdrTypes,
            maxHeight = height,
        )
    }
}
