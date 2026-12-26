package io.github.mrramdn.sevendy.sheet

import android.animation.ValueAnimator
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.progressindicator.LinearProgressIndicator
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.ui.ChoiceGroup
import java.time.LocalDate
import java.time.LocalDateTime

/** How far the line of [ReadingPart] is when it stands still. */
private const val STILL = 40

/** Below the message: that it is still being read. */
class ReadingPart(val root: View) {

    private val progress: LinearProgressIndicator = root.findViewById(R.id.sheet_progress)
    private val text: TextView = root.findViewById(R.id.sheet_reading_text)

    fun show(takesLong: Boolean) {
        val canMove = ValueAnimator.areAnimatorsEnabled()
        if (!canMove && progress.isIndeterminate) {
            // The phone asks for less movement. A line that stands still needs words next to it.
            progress.isIndeterminate = false
            progress.progress = STILL
        }
        val words = when {
            takesLong -> root.context.getString(R.string.sheet_takes_long)
            canMove -> ""
            else -> root.context.getString(R.string.sheet_still_reading)
        }
        // Only when they are other words, because a screen reader says them every time.
        if (text.text.toString() != words) text.text = words
        text.isVisible = words.isNotEmpty()
    }
}

/** What happens to the message when the user agrees. */
class ConsentPart(val root: View, onPrivacy: () -> Unit) {

    private val text: TextView = root.findViewById(R.id.sheet_consent_text)

    init {
        root.findViewById<View>(R.id.sheet_privacy).setOnClickListener { onPrivacy() }
    }

    fun show(isPicture: Boolean) =
        text.setText(if (isPicture) R.string.sheet_consent_picture_text else R.string.sheet_consent_text)
}

/**
 * One or two sentences, with the entries it is about, or a field to make the message shorter. [onType] is called for
 * every change in that field.
 */
class NoticePart(val root: View, private val onType: () -> Unit) {

    private val blocks: BlockList = root.findViewById(R.id.sheet_notice_blocks)
    private val text: TextView = root.findViewById(R.id.sheet_notice_text)
    private val code: TextView = root.findViewById(R.id.sheet_notice_code)
    private val shorten: View = root.findViewById(R.id.sheet_shorten)
    private val typed: EditText = root.findViewById(R.id.sheet_shorten_text)

    val shortened: String get() = typed.text.toString()

    init {
        typed.doAfterTextChanged { if (shorten.isVisible) onType() }
        val copy = root.context.getString(R.string.sheet_copy_code)
        ViewCompat.replaceAccessibilityAction(code, AccessibilityActionCompat.ACTION_CLICK, copy, null)
    }

    /** [tooLong] is the text to make shorter, or null. */
    fun show(notice: SheetNotice, entries: List<SheetBlock>, tooLong: String?) {
        blocks.show(entries)
        text.text = notice.text
        code.isVisible = notice.code.isNotEmpty()
        code.text = root.context.getString(R.string.sheet_code, notice.code)
        code.setOnClickListener { it.context.copyCode(notice.code) }
        shorten.isVisible = tooLong != null
        // Not again after turning the phone, because it is made shorter already.
        if (tooLong != null && typed.text.isEmpty()) typed.setText(tooLong)
    }

    /** The cursor in the field, with the keyboard. */
    fun goToText() {
        typed.requestFocus()
        ViewCompat.getWindowInsetsController(typed)?.show(WindowInsetsCompat.Type.ime())
    }
}

/** What was found in the message, with what still has to be answered. */
class ResultPart(val root: View, private val term: View, private val actions: ResultActions) {

    private val sent: View = root.findViewById(R.id.sheet_sent)
    private val sentTitle: TextView = root.findViewById(R.id.sheet_sent_title)
    private val sentDays: ChoiceGroup = root.findViewById(R.id.sheet_sent_days)
    private val whichTerm: View = root.findViewById(R.id.sheet_which_term)
    private val whichTermTitle: View = root.findViewById(R.id.sheet_which_term_title)
    private val oldClasses: TextView = root.findViewById(R.id.sheet_old_classes)
    private val terms: ChoiceGroup = root.findViewById(R.id.sheet_terms)
    private val blocks: BlockList = root.findViewById(R.id.sheet_blocks)
    private val hint: View = root.findViewById(R.id.sheet_hint)
    private val period: TextView = term.findViewById(R.id.sheet_term_period)
    private val guessed: View = term.findViewById(R.id.sheet_term_guessed)
    private val changeTerm: View = term.findViewById(R.id.sheet_term_change)

    fun show(result: SheetState.Result, found: List<SheetBlock>, today: LocalDate) {
        val sheet = result.sheet
        sent.isVisible = sheet.showsSendingDay && !result.isExample
        showSendingDay(sheet, today)
        whichTerm.isVisible = sheet.needsTerm || sheet.isNewTerm != null
        showTerms(sheet)
        blocks.show(found, actions.takeUnless { result.isExample })
        // What waits says itself what to do.
        hint.isVisible = !result.isExample && found.any { it.tap != Tap.NOTHING && !it.isWaiting }
        term.isVisible = sheet.showsTerm && !result.isExample
        period.text = Wording.period(sheet.term.firstDay, sheet.term.lastDay)
        guessed.isVisible = sheet.isTermGuessed
        changeTerm.setOnClickListener { actions.pickTerm(sheet.term) }
    }

    private fun showSendingDay(sheet: MessageSheet, today: LocalDate) {
        sentTitle.setText(
            when {
                !sheet.needsSendingDay -> R.string.sheet_sent
                sheet.isFromNight -> R.string.sheet_sent_at_night
                else -> R.string.sheet_after_midnight
            },
        )
        val day = sheet.sendingDay
        val near = sheet.likelyDays
        val chosen = if (day in near) near.indexOf(day) else near.size
        val other = if (day in near) root.context.getString(R.string.sheet_other_day) else nameOf(day, today)
        val words = near.map { nameOf(it, today) } + other
        sentDays.show(words, chosen.takeUnless { sheet.needsSendingDay }) { index ->
            near.getOrNull(index)?.let { sentDays.post { actions.decide { countFrom(it) } } }
        }
        // By its tap and not by the choice, so that another day can be picked when it is chosen already.
        sentDays.getChildAt(near.size).setOnClickListener { actions.pickSendingDay(day) }
    }

    private fun showTerms(sheet: MessageSheet) {
        val lastDay = sheet.lastDayOfOldClasses ?: return
        val words = root.context.getString(R.string.sheet_old_classes, Wording.fullDate(lastDay))
        // Only when it is another day, because a screen reader says it every time.
        if (oldClasses.text.toString() != words) oldClasses.text = words
        val names = listOf(R.string.sheet_this_term, R.string.sheet_new_term).map { root.context.getString(it) }
        val chosen = sheet.isNewTerm?.let { if (it) 1 else 0 }
        terms.show(names, chosen) { index ->
            if (index == 0) terms.post { actions.decide { inThisTerm() } }
        }
        // By its tap and not by the choice, as above: a new term begins on a day that only the user knows.
        terms.getChildAt(1).setOnClickListener { actions.pickFirstDay() }
    }

    private fun nameOf(day: LocalDate, today: LocalDate): String = when (day) {
        today -> root.context.getString(R.string.sheet_sent_today)
        today.minusDays(1) -> root.context.getString(R.string.sheet_sent_yesterday)
        else -> Wording.shortDate(day, today)
    }

    /** What has to be answered first, or null. */
    fun waiting(sheet: MessageSheet): View? = when {
        sheet.needsSendingDay -> sentTitle
        sheet.needsTerm -> whichTermTitle
        else -> blocks.waiting()
    }
}

/** More weekly classes than this are only counted, because the user has just seen them all. */
private const val MAX_CLASSES = 3

/** What was saved, and when the first reminder comes. */
class SavedPart(val root: View, onTurnOn: () -> Unit) {

    private val classes: View = root.findViewById(R.id.sheet_saved_classes)
    private val count: TextView = root.findViewById(R.id.sheet_saved_count)
    private val period: TextView = root.findViewById(R.id.sheet_saved_period)
    private val blocks: BlockList = root.findViewById(R.id.sheet_saved_blocks)
    private val reminder: TextView = root.findViewById(R.id.sheet_reminder)
    private val turnOn: View = root.findViewById(R.id.sheet_turn_on)

    init {
        turnOn.setOnClickListener { onTurnOn() }
    }

    fun show(saved: SheetState.Saved, timetable: Timetable, now: LocalDateTime, problem: ReminderStatus?) {
        val isMany = saved.classes.size > MAX_CLASSES
        classes.isVisible = isMany
        if (isMany) countClasses(saved)
        val weekly = if (isMany) emptyList() else saved.classes
        blocks.show(savedBlocks(root.context, saved.entries, weekly, timetable, now))
        reminder.showIfAny(if (saved.canRemind) reminderText(saved, now.toLocalDate(), problem) else "")
        turnOn.isVisible = saved.canRemind && problem != null
    }

    private fun countClasses(saved: SheetState.Saved) {
        val areClasses = saved.classes.all { it.kind == Kind.CLASS }
        val words = if (areClasses) R.string.sheet_saved_classes else R.string.sheet_saved_weekly
        count.text = root.context.getString(words, saved.classes.size)
        val held = saved.classes.filter { it.isLecture }.ifEmpty { saved.classes }
        period.text = Wording.period(held.minOf { it.firstDay }, held.maxOf { it.lastDay })
    }

    private fun reminderText(saved: SheetState.Saved, today: LocalDate, problem: ReminderStatus?): String {
        val context = root.context
        if (problem == ReminderStatus.CHANNEL_OFF) return context.getString(R.string.one_kind_off)
        if (problem != null) return context.getString(R.string.sheet_reminders_off)
        val first = saved.firstReminder ?: return context.getString(R.string.sheet_no_reminder)
        val day = first.toLocalDate()
        val isNear = day <= today.plusDays(2)
        val words = if (isNear) Wording.away(day, today).lowercase() else Wording.date(day, today)
        return context.getString(R.string.sheet_first_reminder, words, Wording.time(first.toLocalTime()))
    }
}
