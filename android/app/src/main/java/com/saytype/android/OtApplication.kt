package com.saytype.android

import android.app.Application
import android.content.Context
import com.saytype.android.core.CoreGraph

class OtApplication : Application() {
    val core: CoreGraph by lazy { CoreGraph(this) }
}

val Context.core: CoreGraph get() = (applicationContext as OtApplication).core
