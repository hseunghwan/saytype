package com.saytype.android.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object AppIcons {
    val Home = line("home", "M4 11.2 12 4.5l8 6.7V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z", "M9 15.5v-1M12 16.5v-3.5M15 15.5v-1")
    val History = line("history", "M4 12a8 8 0 1 0 2.6-5.9L4 8.5", "M4 4.5v4h4", "M12 8v4.3l2.8 1.7")
    val Dictionary = line("dictionary", "M6.5 4H18a1 1 0 0 1 1 1v15H6.5A1.5 1.5 0 0 1 5 18.5V5.5A1.5 1.5 0 0 1 6.5 4z", "M5 18.5A1.5 1.5 0 0 1 6.5 17H19", "M9 13l3-6.5 3 6.5M10 11h4")
    val Server = line("server", "M5 5h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", "M5 13h14a1 1 0 0 1 1 1v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1z", "M7.5 8h.01M7.5 16h.01M11 8h5.5M11 16h5.5")
    val Settings = line("settings", "M4 7h8M18 7h2M4 17h2M12 17h8", "M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z", "M9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z")
    val Back = line("back", "M19 12H5.5M11 6l-6 6 6 6", mirrored = true)
    val Chevron = line("chevron", "M9.5 6l6 6-6 6", mirrored = true)
    val Close = line("close", "M6.5 6.5l11 11M17.5 6.5l-11 11")
    val Check = line("check", "M5 12.5l4.5 4.5L19 7.5")
    val Mic = line("mic", "M12 3.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3z", "M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3")
    val MicOff = line("mic_off", "M9 9v2.5a3 3 0 0 0 4.8 2.4M15 11V6.5a3 3 0 0 0-5.7-1.3", "M5.5 11.5a6.5 6.5 0 0 0 10.5 5.1M18.5 11.5a6.5 6.5 0 0 1-.4 2.2M12 18v3M4 4l16 16")
    val Bars = line("bars", "M4 10.5v3M8 7v10M12 4v16M16 7.5v9M20 10.5v3")
    val Edit = line("edit", "M4.5 19.5l1-4L16 5l3 3L8.5 18.5z", "M13.7 7.3l3 3", "M13 19.5h6.5")
    val Translate = line("translate", "M3.5 6h9M8 4v2M10.5 6c-.7 3.5-3.2 6.3-6.5 7.5M5.5 6c.8 3 3 5.8 5.5 7", "M12 20l4-9.5 4 9.5M13.4 17h5.2")
    val Compose = line("compose", "M4 6h9M4 11h6M4 16h5", "M16.5 8.5l1.3 3.7 3.7 1.3-3.7 1.3-1.3 3.7-1.3-3.7-3.7-1.3 3.7-1.3z")
    val Search = line("search", "M10.8 4.5a6.3 6.3 0 1 1 0 12.6 6.3 6.3 0 0 1 0-12.6z", "M15.5 15.5l4.3 4.3")
    val Add = line("add", "M12 5v14M5 12h14")
    val Delete = line("delete", "M4.5 7h15M9.5 7V4.5h5V7M6.5 7l.8 11.6a1 1 0 0 0 1 .9h7.4a1 1 0 0 0 1-.9L17.5 7M10.3 11v4.5M13.7 11v4.5")
    val Copy = line("copy", "M9.5 8.5h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-9a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z", "M5.5 15.5a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1h9a1 1 0 0 1 1 1")
    val Share = line("share", "M12 15V4M8 7.5L12 3.7l4 3.8", "M7 11H5.5v8.5h13V11H17")
    val AudioFile = line("audio_file", "M6 3.5h8l4.5 4.5v11.5a1 1 0 0 1-1 1H6.5a1 1 0 0 1-1-1V4.5", "M9 13.5v2M12 11.5v6M15 13v3")
    val Play = solid("play", "M8 5.3v13.4a.7.7 0 0 0 1.1.6l10-6.7a.7.7 0 0 0 0-1.2l-10-6.7A.7.7 0 0 0 8 5.3z")
    val Pause = solid("pause", "M7 5h3.2v14H7zM13.8 5H17v14h-3.2z")
    val Retry = line("retry", "M19.5 12a7.5 7.5 0 1 1-2.3-5.4L19.5 9", "M19.5 4.5V9H15")
    val More = line("more", "M12 5.5h.01M12 12h.01M12 18.5h.01", width = 2.6f)
    val Eye = line("eye", "M3 12c2-4 5.2-6 9-6s7 2 9 6c-2 4-5.2 6-9 6s-7-2-9-6z", "M12 9.3a2.7 2.7 0 1 1 0 5.4 2.7 2.7 0 0 1 0-5.4z")
    val EyeOff = line("eye_off", "M9.5 6.4A9.7 9.7 0 0 1 12 6c3.8 0 7 2 9 6a13 13 0 0 1-2.4 3.3M6 8a12.5 12.5 0 0 0-3 4c2 4 5.2 6 9 6 1.7 0 3.2-.4 4.5-1.1M4 4l16 16M10 10.2a2.7 2.7 0 0 0 3.8 3.8")
    val Paste = line("paste", "M9 5.5H6.5a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h11a1 1 0 0 0 1-1v-12a1 1 0 0 0-1-1H15", "M9 4h6v3.5H9z", "M9 12h6M9 15.5h4")
    val Info = line("info", "M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z", "M12 11.5V16M12 8.2h.01")
    val Warning = line("warning", "M12 4.5l8.3 14.5H3.7z", "M12 10v4M12 16.5h.01")
    val Bubble = line("bubble", "M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v8.5A1.5 1.5 0 0 1 19 16h-6l-4 4v-4H5a1.5 1.5 0 0 1-1.5-1.5V6A1.5 1.5 0 0 1 5 4.5z", "M9 9.2v2M12 8v4.5M15 9.2v2")
    val Keyboard = line("keyboard", "M4.5 6.5h15a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z", "M7 10h.01M10.3 10h.01M13.7 10h.01M17 10h.01M8.5 14h7")
    val Phone = line("phone", "M8 3.5h8a1.5 1.5 0 0 1 1.5 1.5v14a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 19V5A1.5 1.5 0 0 1 8 3.5z", "M11 17.5h2")
    val Computer = line("computer", "M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", "M9 19.5h6M12 16v3.5")
    val Cloud = line("cloud", "M7.5 18.5a4 4 0 0 1-.6-7.9 5.3 5.3 0 0 1 10.3-.6 4.3 4.3 0 0 1-.4 8.5z")
    val Overlay = line("overlay", "M5.5 8.5h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-9a1 1 0 0 1-1-1v-9a1 1 0 0 1 1-1z", "M9 5.5a1 1 0 0 1 1-1h8.5a1 1 0 0 1 1 1V14a1 1 0 0 1-1 1")
    val Battery = line("battery", "M4.5 8h12a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-12a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1z", "M20.5 11v2M7 11v2M10.5 11v2M14 11v2")
    val Globe = line("globe", "M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z", "M4 12h16M12 4c2.3 2.2 3.5 5 3.5 8s-1.2 5.8-3.5 8c-2.3-2.2-3.5-5-3.5-8S9.7 6.2 12 4z")
    val Contrast = line("contrast", "M12 4a8 8 0 1 1 0 16 8 8 0 0 1 0-16z", "M12 4v16M12 8l5.7-1.7M12 12h8M12 16l5.7 1.7")
    val Vibrate = line("vibrate", "M9.5 5h5a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", "M5.5 8.5v7M18.5 8.5v7M2.8 10.5v3M21.2 10.5v3")
    val Timer = line("timer", "M12 6.5a7 7 0 1 1 0 14 7 7 0 0 1 0-14z", "M12 10v3.7M10 3.5h4M18 6.5l1.3 1.3")
    val Polish = line("polish", "M5 19.5L14.5 10M12.7 8.2l3.1 3.1", "M17 3.5v4M15 5.5h4M20 12v3M18.5 13.5h3M8 4.5v3M6.5 6h3")
    val Variants = line("variants", "M5 7h9a3 3 0 0 1 3 3v9M14.5 16.5L17 19l2.5-2.5M5 7v12")
    val Document = line("document", "M6.5 3.5H14l4 4V19.5a1 1 0 0 1-1 1H6.5a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z", "M8.5 11h7M8.5 14.5h7M8.5 7.5h3")
    val Select = line("select", "M4.5 8V5.5a1 1 0 0 1 1-1H8M16 4.5h2.5a1 1 0 0 1 1 1V8M19.5 16v2.5a1 1 0 0 1-1 1H16M8 19.5H5.5a1 1 0 0 1-1-1V16", "M8.5 12l2.5 2.5 4.5-5")
    val Hold = line("hold", "M12 13.5V6.8a1.8 1.8 0 0 1 3.6 0", "M9 20.5l-3.3-4.7a1.6 1.6 0 0 1 2.5-2L9.5 15V9.5a1.6 1.6 0 0 1 3.2 0V13l4 .8a2 2 0 0 1 1.6 2.2l-.5 4.5", "M6 7.5a5.5 5.5 0 0 1 10.2-2.8")
    val Swipe = line("swipe", "M4 8h15M15.5 4.5L19 8l-3.5 3.5", "M9.5 20.5v-6a1.5 1.5 0 0 1 3 0v3l3 .7a1.5 1.5 0 0 1 1.2 1.6l-.1.7", mirrored = false)

    private fun line(name: String, vararg paths: String, width: Float = 1.7f, mirrored: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).apply {
            paths.forEach {
                addPath(
                    addPathNodes(it),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private fun solid(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        }.build()
}
