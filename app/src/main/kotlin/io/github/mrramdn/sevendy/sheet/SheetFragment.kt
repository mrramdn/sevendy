package io.github.mrramdn.sevendy.sheet

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.ChatText
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.SheetWording
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.data.FromMessage
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.remind.TurnOnReminders
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import io.github.mrramdn.sevendy.ui.BottomSheet
import io.github.mrramdn.sevendy.ui.MarkedWords
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.whileSeen
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

/** What lies over the chat. The one place that decides by the [SheetState] what is shown and what can be done. */
class SheetFragment : BottomSheet(R.layout.sheet) {

    private val model: SheetViewModel by activityViewModels { SheetActivity.MODELS }

    /** Only for the timetable, because that has the colours of the courses. */
    private val agenda: AgendaViewModel by activityViewModels { SheetActivity.MODELS }

    private val screens = ScreenOpener(this, ::requireView, above = R.id.sheet_buttons)
    private val actions = ResultActions(this, { model }, screens, onClosed = ::refresh)
    private val form = registerForActivityResult(FormContract()) { if (it != null) finishWriting(it) }
    private val photo = registerForActivityResult(PickVisualMedia()) { picked ->
        if (picked != null) {
            startActivity(SheetActivity.picture(requireContext(), picked, model.caption))
            requireActivity().finish()
        }
    }
    private val reminders = TurnOnReminders(this, ::requireActivity, ::openPage, onAnswer = ::refresh)

    private lateinit var title: TextView
    private lateinit var close: View
    private lateinit var scroll: NestedScrollView
    private lateinit var remark: TextView
    private lateinit var message: MessagePart
    private lateinit var reading: ReadingPart
    private lateinit var consent: ConsentPart
    private lateinit var notice: NoticePart
    private lateinit var result: ResultPart
    private lateinit var saved: SavedPart
    private lateinit var caption: View
    private lateinit var term: View
    private lateinit var buttons: SheetButtons

    private var picture: Bitmap? = null
    private var shown: Pair<SheetState, Timetable>? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        // The cross lets it slide away, as a swipe does.
        dialog.dismissWithAnimation = true
        // The sheet keeps clear of the bars of the phone itself, and with this of the keyboard as well.
        @Suppress("DEPRECATION") // What took its place only works from Android 11 on.
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        title = view.findViewById(R.id.sheet_title)
        close = view.findViewById(R.id.sheet_close)
        scroll = view.findViewById(R.id.sheet_scroll)
        remark = view.findViewById(R.id.sheet_remark)
        term = view.findViewById(R.id.sheet_term)
        message = MessagePart(view.findViewById(R.id.sheet_message))
        reading = ReadingPart(view.findViewById(R.id.sheet_reading))
        consent = ConsentPart(view.findViewById(R.id.sheet_consent)) {
            screens.open { requireContext().openPrivacy() }
        }
        notice = NoticePart(view.findViewById(R.id.sheet_notice), onType = ::showShortening)
        result = ResultPart(view.findViewById(R.id.sheet_result), term, actions)
        caption = view.findViewById(R.id.sheet_caption)
        view.findViewById<View>(R.id.sheet_caption_read).setOnClickListener { model.readCaption() }
        saved = SavedPart(view.findViewById(R.id.sheet_saved), reminders::ask)
        buttons = SheetButtons(view.findViewById(R.id.sheet_buttons))
        close.setOnClickListener { leave() }
        actions.listen(savedInstanceState)

        // Without the agenda there are no colours yet, so until then the sheet is still opening.
        val shown = combine(model.state, model.noSpace, agenda.agenda) { state, _, agenda ->
            if (agenda == null) SheetState.Opening to Timetable() else state to agenda.timetable
        }
        viewLifecycleOwner.whileSeen(shown) { (state, timetable) ->
            unpackPicture()
            show(state, timetable)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        actions.save(outState)
    }

    /** By going back, a swipe down, a tap beside the sheet or the cross. Not when the phone is turned. */
    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        activity?.finish()
    }

    private fun leave() = requireDialog().cancel()

    private suspend fun unpackPicture() {
        val jpeg = (model.message as? Message.Picture)?.jpeg
        if (jpeg == null || picture != null) return
        picture = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) }
    }

    /** Once more what is there, when something else than the state has changed. */
    private fun refresh() {
        val (state, timetable) = shown ?: return
        if (view != null) show(state, timetable)
    }

    private fun show(state: SheetState, timetable: Timetable) {
        val before = shown?.first
        shown = state to timetable
        val note = noticeOf(state, model.message is Message.Picture, resources)
        val blocks = (state as? SheetState.Result)?.let { SheetBlocks(requireContext(), it.sheet, now()) }

        reading.root.isVisible = state is SheetState.Reading || state is SheetState.Opening
        consent.root.isVisible = state is SheetState.AskConsent
        notice.root.isVisible = note != null
        result.root.isVisible = state is SheetState.Result
        saved.root.isVisible = state is SheetState.Saved
        caption.isVisible = model.caption.isNotBlank() && state.isDone
        term.isVisible = false
        close.isInvisible = state is SheetState.Saved
        val hadRemark = remark.isVisible
        val words = remarkOf(state)
        remark.showIfAny(words)
        // The second tap of a double tap must not go past what it says, because nobody can have read that yet.
        if (words.isNotEmpty() && state !== before) buttons.startAgain()
        showMessage(state, blocks?.marks().orEmpty())
        // Nothing is lost by a tap beside the sheet, except the answers that were given in the result.
        requireDialog().setCanceledOnTouchOutside(state !is SheetState.Result)

        when (state) {
            SheetState.Opening -> showReading(R.string.sheet_opening, takesLong = false)
            is SheetState.Reading -> {
                val isPicture = model.message is Message.Picture
                val words = if (isPicture) R.string.sheet_reading_picture else R.string.sheet_reading
                showReading(words, state.takesLong)
            }
            SheetState.AskConsent -> showConsent()
            is SheetState.Result -> showResult(state, checkNotNull(blocks).all())
            is SheetState.Saved -> showSaved(state, timetable)
            else -> showNotice(state, checkNotNull(note), timetable)
        }
        // The top has something new to read. Not after an answer, because then the user is somewhere in the middle.
        val isNews = before?.javaClass != state.javaClass || words.isNotEmpty() && !hadRemark
        if (before != null && isNews) scroll.scrollTo(0, 0)
    }

    /** Only when it is another one, because a screen reader says it every time. */
    private fun showTitle(words: String) {
        if (title.text.toString() != words) title.text = words
    }

    private fun remarkOf(state: SheetState): String {
        val noSpace = model.noSpace.value
        return when {
            noSpace != null -> getString(noSpace)
            state !is SheetState.Result -> ""
            state.isExample -> getString(R.string.sheet_example)
            state.isOutdated -> getString(R.string.sheet_outdated)
            else -> ""
        }
    }

    private fun showMessage(state: SheetState, marks: List<MarkedWords>) {
        val came = model.message
        val isShortened = state is SheetState.Failed && state.reason == Reason.TOO_LONG && came is Message.Text
        if (state is SheetState.Saved || state is SheetState.NothingToRead || isShortened) return message.hide()
        when (came) {
            null -> message.hide()
            is Message.Text -> {
                val name = when (state) {
                    SheetState.AskConsent -> R.string.sheet_message_to_send
                    SheetState.LookFirst -> R.string.sheet_message_copied
                    else -> R.string.sheet_message
                }
                message.showText(if (state is SheetState.Result) state.sheet.message else textOf(came), name, marks)
            }
            is Message.Picture -> {
                val isAsking = state == SheetState.AskConsent
                message.showPicture(picture, if (isAsking) R.string.sheet_message_to_send else R.string.sheet_picture)
            }
        }
    }

    /** What is sent and saved: without the names and numbers of who sent it. */
    private fun textOf(message: Message.Text): String = ChatText.clean(message.text, now().toLocalDate()).text

    private fun showReading(words: Int, takesLong: Boolean) {
        showTitle(getString(words))
        reading.show(takesLong)
        buttons.show(button(R.string.close, ::leave), writeButton().takeIf { takesLong }, isQuiet = true)
    }

    private fun showConsent() {
        val isPicture = model.message is Message.Picture
        showTitle(getString(if (isPicture) R.string.sheet_consent_picture_title else R.string.consent_title))
        consent.show(isPicture)
        buttons.show(button(R.string.sheet_agree) { model.giveConsent() }, writeButton(), isColumn = true)
    }

    private fun showNotice(state: SheetState, note: SheetNotice, timetable: Timetable) {
        showTitle(note.title)
        val (entries, classes) = (state as? SheetState.AlreadySaved)?.saved ?: FromMessage()
        val tooLong = (model.message as? Message.Text)?.text.takeIf { note.main == Step.SHORTEN }
        notice.show(note, savedBlocks(requireContext(), entries, classes, timetable, now()), tooLong)
        if (tooLong != null) return showShortening()
        buttons.show(buttonFor(note.main), buttonFor(note.second))
    }

    /** The button counts down until the text is short enough, because the end of a long text is out of sight. */
    private fun showShortening() {
        val excess = model.excessOf(notice.shortened)
        if (excess == 0) return buttons.show(buttonFor(Step.SHORTEN), writeButton(), isColumn = true)
        // "1.240", also on a phone that is set to English.
        val number = String.format(Locale.forLanguageTag("id-ID"), "%,d", excess)
        val words = getString(R.string.sheet_too_much, number)
        buttons.showWaiting(SheetButton(words, notice::goToText), writeButton(), isColumn = true)
    }

    private fun buttonFor(step: Step) = button(step.words) { take(step) }

    private fun showResult(state: SheetState.Result, blocks: List<SheetBlock>) {
        val sheet = state.sheet
        showTitle(SheetWording.title(sheet))
        result.show(state, blocks, now().toLocalDate())
        val words = SheetWording.saveButton(sheet)
        when {
            state.isExample -> buttons.show(button(R.string.close, ::leave), isQuiet = true)
            !sheet.isReady -> buttons.showWaiting(SheetButton(words) { goTo(result.waiting(sheet)) })
            sheet.rows.none { it.isIncluded } -> buttons.show(SheetButton(words, ::leave), isQuiet = true)
            else -> buttons.show(SheetButton(words) { model.save() })
        }
    }

    private fun showSaved(state: SheetState.Saved, timetable: Timetable) {
        showTitle(getString(R.string.saved))
        saved.show(state, timetable, now(), ReminderStatus.of(requireContext())?.takeIf { it.isOff })
        val undo = button(R.string.undo) { model.undo() }
        buttons.show(button(R.string.sheet_done, ::leave), undo.takeIf { state.canUndo })
    }

    private fun button(words: Int, onTap: () -> Unit) = SheetButton(getString(words), onTap)

    private fun writeButton() = button(R.string.write_yourself, ::write)

    private fun take(step: Step) = when (step) {
        Step.WRITE -> write()
        Step.CLOSE -> leave()
        Step.RETRY -> model.retry()
        Step.SHORTEN -> model.shorten(notice.shortened)
        Step.PICK_PHOTO -> screens.open { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        Step.OPEN_AGENDA -> openSaved()
        Step.READ_AGAIN -> model.readAgain()
        Step.READ_ANYWAY -> model.readAnyway()
    }

    /** Scrolls to what has to be answered, and lets a screen reader go on from there. */
    @SuppressLint("AccessibilityFocus") // The user asked for it, with a tap on a button that says what is missing.
    private fun goTo(view: View?) {
        if (view == null) return
        val place = Rect()
        view.getDrawingRect(place)
        scroll.offsetDescendantRectToMyCoords(view, place)
        // Not right to the edge, because what is there fades.
        val top = maxOf(0, place.top - scroll.verticalFadingEdgeLength)
        if (ValueAnimator.areAnimatorsEnabled()) scroll.smoothScrollTo(0, top) else scroll.scrollTo(0, top)
        view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
    }

    private fun openPage(page: Intent) = screens.open { startActivity(page) }

    /** With the details when it is about one entry. */
    private fun openSaved() {
        val saved = (model.state.value as? SheetState.AlreadySaved)?.saved ?: return
        val only = saved.entries.singleOrNull().takeIf { saved.classes.isEmpty() } ?: return openAgenda()
        openAgenda(MainActivity.intent(requireContext(), only.id))
    }

    /** Sevendy as it was, but not when that is the note this sheet was opened from. */
    private fun agenda(): Intent {
        val isNote = (model.message as? Message.Text)?.writtenOn != null
        return if (isNote) MainActivity.agenda(requireContext()) else MainActivity.intent(requireContext())
    }

    private fun openAgenda(screen: Intent = agenda()) {
        startActivity(screen)
        requireActivity().finish()
    }

    private fun write() {
        val request = FormRequest(
            form = model.typed ?: EventForm(),
            message = (model.message as? Message.Text)?.let { textOf(it) }.orEmpty(),
            // A class that moves or is cancelled has to be changed there, and the form would only add something.
            offersAgenda = shown?.second?.classes.orEmpty().isNotEmpty(),
        )
        screens.open { form.launch(request) }
    }

    private fun finishWriting(result: FormResult) =
        if (result.end == FormEnd.SHOW_AGENDA) openAgenda() else model.saveByHand(result.form)

    private fun now() = (requireActivity().application as SevendyApp).now()

    companion object {
        const val TAG = "sheet"
    }
}
