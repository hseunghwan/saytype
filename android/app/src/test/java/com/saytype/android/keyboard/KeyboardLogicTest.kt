package com.saytype.android.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.VoiceMode
import com.saytype.android.core.settings.ServerSettings
import com.saytype.android.core.settings.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLogicTest {
    private fun field(inputType: Int, imeOptions: Int = 0) = FieldTraits("app", 1, inputType, imeOptions)

    @Test
    fun deletesWholeGraphemes() {
        assertEquals(1, Graphemes.lastLength("abc"))
        assertEquals(2, Graphemes.lastLength("hi👍"))
        assertEquals("👨‍👩‍👧".length, Graphemes.lastLength("ok👨‍👩‍👧"))
        assertEquals("🇰🇷".length, Graphemes.lastLength("🇰🇷🇰🇷"))
        assertEquals(1, Graphemes.lastLength("한글"))
        assertEquals("e\u0301".length, Graphemes.lastLength("cafe\u0301"))
    }

    @Test
    fun returnKeyFollowsTheField() {
        val text = InputType.TYPE_CLASS_TEXT
        val multiline = text or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertEquals(ReturnKey.Search, field(text, EditorInfo.IME_ACTION_SEARCH).returnKey)
        assertEquals(ReturnKey.Send, field(text, EditorInfo.IME_ACTION_SEND).returnKey)
        assertEquals(ReturnKey.Enter, field(text).returnKey)
        assertEquals(ReturnKey.NewLine, field(multiline).returnKey)
        assertEquals(
            ReturnKey.NewLine,
            field(multiline, EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION).returnKey,
        )
    }

    @Test
    fun recognizesPasswordsWithoutCatchingOtherFields() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(field(text or InputType.TYPE_TEXT_VARIATION_PASSWORD).isPassword)
        assertTrue(field(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD).isPassword)
        assertTrue(field(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD).isPassword)
        assertTrue(field(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD).isPassword)
        assertFalse(field(text or InputType.TYPE_TEXT_VARIATION_URI).isPassword)
        assertFalse(field(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE).isPassword)
    }

    @Test
    fun readinessNamesTheFirstThingToFix() {
        val connected = Settings(server = ServerSettings(baseUrl = ServerSettings.EXAMPLE_BASE_URL, token = "t"))
        assertEquals(Readiness.Loading, Readiness.of(null, microphoneGranted = true, password = false))
        assertEquals(Readiness.NoServer, Readiness.of(Settings(), microphoneGranted = false, password = false))
        assertEquals(Readiness.NoMicrophone, Readiness.of(connected, microphoneGranted = false, password = false))
        assertEquals(Readiness.Ready, Readiness.of(connected, microphoneGranted = true, password = false))
        assertEquals(Readiness.Password, Readiness.of(connected, microphoneGranted = true, password = true))
    }

    @Test
    fun theChooserPicksTheTileUnderTheFinger() {
        val english = LanguageCode("en")
        val hold = Hold(Anchor.Mic, anchorTop = 200f, choices = Choice.forMic(listOf(english, LanguageCode("ja"))))
        assertEquals(Choice.Speak(VoiceMode.Dictation), hold.moveTo(50f, 100f, 900f).active)
        assertEquals(Choice.Speak(VoiceMode.Translation(english)), hold.moveTo(450f, 100f, 900f).active)
        assertEquals(Choice.Speak(VoiceMode.Translation(LanguageCode("ja"))), hold.moveTo(2_000f, -40f, 900f).active)
        assertNull(hold.moveTo(450f, 100f, 900f).moveTo(450f, 260f, 900f).active)
    }

    @Test
    fun theChooserOffersToAddALanguageOnlyWhenNoneIsSet() {
        assertEquals(listOf(Choice.Speak(VoiceMode.Dictation), Choice.AddLanguage), Choice.forMic(emptyList()))
        assertFalse(Choice.AddLanguage in Choice.forMic(listOf(LanguageCode("en"))))
    }
}
