package com.saytype.android

import android.content.Context
import android.content.Intent
import android.net.Uri

enum class AppLink(val host: String) {
    Home("home"),
    History("history"),
    Dictionary("dictionary"),
    Server("server"),
    Settings("settings"),
    TranslationTargets("translation-targets"),
    Microphone("microphone"),
    BubbleSetup("bubble-setup"),
    ;

    companion object {
        const val SCHEME = "saytype"

        fun parse(scheme: String?, host: String?): AppLink? = if (scheme == SCHEME) entries.firstOrNull { it.host == host } else null
    }
}

fun Context.open(link: AppLink) = startActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse("${AppLink.SCHEME}://${link.host}"))
        .setPackage(packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
)
