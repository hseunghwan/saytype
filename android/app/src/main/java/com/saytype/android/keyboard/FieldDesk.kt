package com.saytype.android.keyboard

import com.saytype.android.core.session.RewriteScope
import com.saytype.android.core.text.EditorContext
import com.saytype.android.core.text.TextTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Edit(val session: Int, val start: Int, val lead: String, val old: String, val new: String)

sealed interface EditHistory {
    data object Empty : EditHistory

    data class Undoable(val edit: Edit) : EditHistory

    data class Redoable(val edit: Edit) : EditHistory
}

class HeldText(val text: String, internal val target: FieldTarget, internal val scope: RewriteScope?)

class FieldDesk(private val watch: CorrectionWatch) {
    private val _field = MutableStateFlow<Field?>(null)
    val field: StateFlow<Field?> = _field.asStateFlow()

    private val _history = MutableStateFlow<EditHistory>(EditHistory.Empty)
    val history: StateFlow<EditHistory> = _history.asStateFlow()

    private val _held = MutableStateFlow<HeldText?>(null)
    val held: StateFlow<HeldText?> = _held.asStateFlow()

    private var sessions = 0

    fun open(traits: FieldTraits, editor: Editor, restarting: Boolean) {
        val previous = _field.value
        val same = restarting && previous != null && previous.traits == traits && traits.hasOwnView
        val session = if (same) previous.session else ++sessions
        if (!same) _history.value = EditHistory.Empty
        _field.value = Field(session, traits, editor)
    }

    fun close() {
        watch.settle()
        _field.value = null
        _history.value = EditHistory.Empty
    }

    fun target(learns: Boolean): FieldTarget? =
        _field.value?.takeUnless { it.traits.isPassword }?.let { FieldTarget(this, it, learns && it.traits.allowsLearning) }

    fun resumeHeld() {
        val held = _held.value ?: return
        if (held.target.locate() != null) {
            _held.value = null
            held.target.apply(held.scope, held.text)
        }
    }

    fun insertHeld(): Boolean {
        val held = _held.value ?: return false
        val target = target(learns = false) ?: return false
        target.context()
        _held.value = null
        return target.insert(held.text)
    }

    fun dropHeld() {
        _held.value = null
    }

    fun observe() {
        val field = _field.value ?: return
        if (field.traits.allowsLearning) field.read()?.let { watch.observe(field.traits, it.whole) }
    }

    fun settleEdits() {
        observe()
        watch.settle()
    }

    fun undo(): Boolean {
        val edit = (_history.value as? EditHistory.Undoable)?.edit ?: return false
        watch.drop()
        return swap(edit, edit.new, edit.old).also { _history.value = if (it) EditHistory.Redoable(edit) else EditHistory.Empty }
    }

    fun redo(): Boolean {
        val edit = (_history.value as? EditHistory.Redoable)?.edit ?: return false
        return swap(edit, edit.old, edit.new).also { _history.value = if (it) EditHistory.Undoable(edit) else EditHistory.Empty }
    }

    private fun swap(edit: Edit, from: String, to: String): Boolean {
        val field = _field.value?.takeIf { it.session == edit.session } ?: return false
        return field.replaceAt(edit.start, edit.lead, from, to)
    }

    internal fun hold(held: HeldText) {
        _held.value = held
    }

    internal fun applied(field: Field, edit: Edit, learns: Boolean) {
        _history.value = EditHistory.Undoable(edit)
        if (learns) field.read()?.let { watch.begin(field.traits, edit.new, it.whole) }
    }
}

private const val LEAD_CHARS = 24

private fun Field.replaceAt(start: Int, lead: String, from: String, to: String): Boolean {
    val cursor = editor.selectionStart() ?: return false
    val selectedLength = editor.selected().length
    val found = editor.select(start, start + from.length) &&
        editor.selected() == from &&
        editor.before(LEAD_CHARS)?.endsWith(lead) == true
    if (!found) {
        editor.select(cursor, cursor + selectedLength)
        return false
    }
    return editor.commit(to)
}

class FieldTarget(
    private val desk: FieldDesk,
    private val origin: Field,
    private val learns: Boolean,
) : TextTarget {
    private var snapshot = EditorContext.Empty

    val isPartial: Boolean
        get() = snapshot.before.length == EditorContext.MAX_SIDE || snapshot.after.length == EditorContext.MAX_SIDE

    override fun context(): EditorContext = (origin.read() ?: EditorContext.Empty).also { snapshot = it }

    override fun insert(text: String) = apply(scope = null, text)

    override fun replace(scope: RewriteScope, text: String) = apply(scope, text)

    override fun undoLast() = desk.undo()

    override fun redo() = desk.redo()

    internal fun apply(scope: RewriteScope?, text: String): Boolean {
        val field = locate()
        val edit = field?.let { if (scope == null) insertInto(it, text) else replaceIn(it, scope, text) }
        if (field == null || edit == null) {
            desk.hold(HeldText(text, this, scope))
            return false
        }
        desk.applied(field, edit, learns)
        return true
    }

    internal fun locate(): Field? {
        val current = desk.field.value ?: return null
        if (current.session == origin.session) return current
        if (current.traits != origin.traits || !identifiesField(snapshot.whole)) return null
        return current.takeIf { it.read()?.whole == snapshot.whole }
    }

    private fun identifiesField(text: String) = text.length >= MIN_IDENTIFYING_CHARS

    private fun insertInto(field: Field, text: String): Edit? {
        val before = field.read() ?: return null
        val start = field.editor.selectionStart()
        if (!field.editor.commit(text)) return null
        if (!field.traits.isRawKeyField && field.read() == before) return null
        return Edit(field.session, start ?: before.before.length, before.before.takeLast(LEAD_CHARS), before.selected, text)
    }

    private fun replaceIn(field: Field, scope: RewriteScope, text: String): Edit? {
        val now = field.read()?.takeIf { it.whole == snapshot.whole } ?: return null
        val cursor = field.editor.selectionStart() ?: return null
        val (from, to) = snapshot.rangeOf(scope)
        val edit = Edit(
            session = field.session,
            start = cursor - now.before.length + from,
            lead = snapshot.whole.substring(0, from).takeLast(LEAD_CHARS),
            old = snapshot.whole.substring(from, to),
            new = text,
        )
        return edit.takeIf { field.replaceAt(edit.start, edit.lead, edit.old, edit.new) }
    }

    private fun EditorContext.rangeOf(scope: RewriteScope): Pair<Int, Int> = when (scope) {
        RewriteScope.All -> 0 to whole.length
        RewriteScope.Paragraph -> paragraphBounds()
        RewriteScope.Selection -> before.length to before.length + selected.length
    }

    companion object {
        const val MIN_IDENTIFYING_CHARS = 12
    }
}
