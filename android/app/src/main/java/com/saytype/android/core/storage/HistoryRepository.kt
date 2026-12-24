package com.saytype.android.core.storage

import com.saytype.android.core.settings.Retention
import kotlinx.coroutines.flow.Flow
import java.io.File

object RetentionSweep {
    fun cutoff(retention: Retention, nowMs: Long): Long? = when (val seconds = retention.seconds) {
        null -> null
        0L -> Long.MAX_VALUE
        else -> nowMs - seconds * 1000
    }

    fun expired(entries: List<HistoryEntry>, retention: Retention, nowMs: Long): List<HistoryEntry> {
        val cutoff = cutoff(retention, nowMs) ?: return emptyList()
        return entries.filter { it.createdAt < cutoff }
    }
}

class HistoryRepository(private val dao: HistoryDao) {
    val entries: Flow<List<HistoryEntry>> = dao.observeAll()

    suspend fun save(entry: HistoryEntry, retention: Retention): Long? {
        if (retention == Retention.Never) {
            entry.audioPath?.let { File(it).delete() }
            return null
        }
        return dao.insert(entry)
    }

    suspend fun update(entry: HistoryEntry) = dao.update(entry)

    suspend fun delete(entry: HistoryEntry) {
        dao.delete(entry)
        entry.audioPath?.let { File(it).delete() }
    }

    suspend fun sweep(retention: Retention, nowMs: Long) {
        val cutoff = RetentionSweep.cutoff(retention, nowMs) ?: return
        dao.olderThan(cutoff).forEach { entry -> entry.audioPath?.let { File(it).delete() } }
        dao.deleteOlderThan(cutoff)
    }
}

class DictionaryRepository(private val dao: DictionaryDao) {
    val terms: Flow<List<DictionaryTerm>> = dao.observeAll()

    suspend fun termList(): List<String> = dao.terms()

    suspend fun add(term: String, source: TermSource, nowMs: Long): Boolean =
        term.trim().takeIf { it.isNotEmpty() }?.let { dao.insert(DictionaryTerm(term = it, source = source, createdAt = nowMs)) != -1L } ?: false

    suspend fun update(term: DictionaryTerm) = dao.update(term)

    suspend fun delete(ids: List<Long>) = dao.delete(ids)
}
