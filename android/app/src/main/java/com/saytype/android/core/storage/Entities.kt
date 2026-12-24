package com.saytype.android.core.storage

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.saytype.android.core.language.LanguageCode
import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.session.VoiceMode

enum class HistoryStatus { Ok, Silent, Cancelled, Failed }

@Entity(tableName = "history", indices = [Index("createdAt")])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val mode: VoiceMode,
    val rawText: String,
    val refinedText: String,
    val audioPath: String?,
    val status: HistoryStatus,
    val durationMs: Long,
    val wordCount: Int,
    val appPackage: String?,
)

enum class TermSource { Manual, Auto }

@Entity(tableName = "dictionary", indices = [Index(value = ["term"], unique = true)])
data class DictionaryTerm(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val term: String,
    val source: TermSource,
    val createdAt: Long,
)

object VoiceModeCodec {
    @TypeConverter
    fun encode(mode: VoiceMode): String = when (mode) {
        VoiceMode.Dictation -> "dictation"
        VoiceMode.HelpMeWrite -> "help_me_write"
        is VoiceMode.Translation -> "translation:${mode.target.value}"
        is VoiceMode.Rewrite -> "rewrite:${mode.scope.name.lowercase()}"
    }

    @TypeConverter
    fun decode(raw: String): VoiceMode {
        val kind = raw.substringBefore(':')
        val arg = raw.substringAfter(':', "")
        return when (kind) {
            "translation" -> LanguageCode.parse(arg)?.let { VoiceMode.Translation(it) }
            "rewrite" -> RewriteScope.entries.firstOrNull { it.name.equals(arg, ignoreCase = true) }?.let { VoiceMode.Rewrite(it) }
            "help_me_write" -> VoiceMode.HelpMeWrite
            else -> null
        } ?: VoiceMode.Dictation
    }
}
