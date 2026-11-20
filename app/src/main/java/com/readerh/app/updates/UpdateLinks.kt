package com.readerh.app.updates

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.readerh.app.BuildConfig
import org.json.JSONObject

object UpdateLinks {
    val repositoryUrl: String get() = "https://github.com/${BuildConfig.UPDATE_REPOSITORY}"
    val releasesUrl: String get() = "$repositoryUrl/releases"

    private fun configuration(): String = JSONObject()
        .put("id", BuildConfig.APPLICATION_ID)
        .put("url", repositoryUrl)
        .put("author", BuildConfig.UPDATE_REPOSITORY.substringBefore('/'))
        .put("name", "Reader")
        .toString()

    fun openObtainium(context: Context): Boolean {
        val deepLink = "obtainium://app/${Uri.encode(configuration())}"
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)))
            true
        } catch (_: ActivityNotFoundException) {
            open(context, "https://apps.obtainium.imranr.dev/redirect?r=${Uri.encode(deepLink)}")
        }
    }

    fun openReleases(context: Context): Boolean = open(context, releasesUrl)

    private fun open(context: Context, url: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        true
    } catch (_: ActivityNotFoundException) { false }
}
