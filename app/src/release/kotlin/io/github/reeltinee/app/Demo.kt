package io.github.reeltinee.app

import android.content.Context
import android.content.Intent
import okhttp3.OkHttpClient

/** Release builds have no demo catalog: the app always talks to the viewer's own server. */
object Demo {
    const val SERVER = ""

    data class Mode(val signedIn: Boolean, val noServer: Boolean, val sunset: Boolean, val pairPolls: Int = 0, val longRows: Boolean = false, val kids: String? = null, val profiles: String? = null)

    fun mode(intent: Intent?): Mode? = null

    fun household(mode: Mode?): io.github.reeltinee.app.api.ProfileList? = null

    fun http(context: Context, mode: Mode?): OkHttpClient = OkHttpClient()
}
