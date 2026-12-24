package com.saytype.android.core.audio

import android.content.Context
import java.io.File

fun audioRecorder(context: Context, dir: File): AudioRecorder = PcmRecorder(context, dir)
