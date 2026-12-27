package com.nakarat.beta.rules

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

object DetailedRules {
    const val URL = "https://nakarat-6317.apps.grok.bot/nasil-oynanir"

    fun open(context: Context) {
        val uri = Uri.parse(URL)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, uri)
        } catch (_: ActivityNotFoundException) {
            openInBrowser(context, uri)
        } catch (_: Exception) {
            openInBrowser(context, uri)
        }
    }

    private fun openInBrowser(context: Context, uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
