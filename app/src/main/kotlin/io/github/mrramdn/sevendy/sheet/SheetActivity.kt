package io.github.mrramdn.sevendy.sheet

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.intake.Clipboard
import io.github.mrramdn.sevendy.intake.Copied
import io.github.mrramdn.sevendy.intake.LoadedPicture
import io.github.mrramdn.sevendy.intake.Picture
import io.github.mrramdn.sevendy.intake.Shared
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PASTED = "pasted"
private const val IS_SENSITIVE = "is_sensitive"
private const val WAS_PICTURE = "was_picture"
private const val WRITTEN_ON = "written_on"

/** Much more than can be read, and little enough for Android to keep and to draw. */
private const val LONGEST_TEXT = 50_000

/** Lies over whatever was open, also over another app, and reads one message. [SheetFragment] shows it. */
class SheetActivity : IndonesianActivity() {

    private val model: SheetViewModel by viewModels { MODELS }

    /** Another app comes in by the alias in the manifest. It can only share, whatever action it asks for. */
    private val ownAction: String?
        get() = intent.action.takeIf { componentName.className == SheetActivity::class.java.name }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // What was copied can only be read later, see onWindowFocusChanged.
        if (ownAction == ACTION_PASTE && savedInstanceState?.containsKey(PASTED) != true) return
        showSheet()
        // Turning the phone comes here again, and stops a picture that is still loading.
        if (model.isWaiting) begin(savedInstanceState)
    }

    /**
     * For when Android ends the app in the background. Another app may have copied something else by then, and the
     * sheet that comes back has the focus, so [onWindowFocusChanged] is not called.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (ownAction != ACTION_PASTE || model.state.value == SheetState.Opening) return
        val pasted = model.message as? Message.Text
        outState.putString(PASTED, pasted?.text)
        outState.putBoolean(IS_SENSITIVE, pasted?.isSensitive == true)
        outState.putBoolean(WAS_PICTURE, model.missing == Missing.PICTURE_COPIED)
    }

    /** Android gives what was copied only to a window that has the focus, and a sheet over this one would take that. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || ownAction != ACTION_PASTE) return
        if (model.state.value == SheetState.Opening) paste()
        showSheet()
    }

    private fun showSheet() {
        // After turning the phone the old one comes back by itself.
        val isThere = supportFragmentManager.findFragmentByTag(SheetFragment.TAG) != null
        if (!isThere && !supportFragmentManager.isStateSaved) {
            SheetFragment().show(supportFragmentManager, SheetFragment.TAG)
        }
    }

    private fun paste() = when (val copied = Clipboard.read(this)) {
        is Copied.Text -> start(copied.text, isPasted = true, copied.isSensitive)
        Copied.Picture -> model.startWithout(Missing.PICTURE_COPIED)
        Copied.Nothing -> model.startWithout(Missing.NOTHING_COPIED)
    }

    private fun begin(saved: Bundle?) {
        when (ownAction) {
            ACTION_PASTE -> pasteAgain(saved)
            ACTION_NOTE -> model.start(noteIn(intent))
            ACTION_EXAMPLE -> lifecycleScope.launch {
                model.startExample(withContext(Dispatchers.IO) { Example.load(applicationContext) })
            }
            else -> when (val shared = Shared.from(intent)) {
                is Shared.Text -> start(shared.text)
                is Shared.Image -> {
                    model.expect(shared.caption)
                    lifecycleScope.launch { load(shared) }
                }
                null -> model.startWithout(Missing.NOTHING_COPIED)
            }
        }
    }

    private fun noteIn(intent: Intent) = Message.Text(
        text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(),
        isPasted = false,
        writtenOn = intent.getStringExtra(WRITTEN_ON)?.let { LocalDate.parse(it) },
    )

    private fun pasteAgain(saved: Bundle?) {
        val text = saved?.getString(PASTED)
        when {
            text != null -> start(text, isPasted = true, saved.getBoolean(IS_SENSITIVE))
            saved?.getBoolean(WAS_PICTURE) == true -> model.startWithout(Missing.PICTURE_COPIED)
            else -> model.startWithout(Missing.NOTHING_COPIED)
        }
    }

    private fun start(text: String, isPasted: Boolean = false, isSensitive: Boolean = false) =
        model.start(Message.Text(text.take(LONGEST_TEXT), isPasted, isSensitive))

    private suspend fun load(shared: Shared.Image) = when (val picture = Picture.load(this, shared.uri)) {
        is LoadedPicture.Ready -> model.start(Message.Picture(picture.jpeg))
        LoadedPicture.TooLong -> model.startWithout(Missing.PICTURE_TOO_LONG)
        LoadedPicture.Unreadable -> model.startWithout(Missing.PICTURE_UNREADABLE)
    }

    companion object {
        private const val ACTION_PASTE = "io.github.mrramdn.sevendy.PASTE"
        private const val ACTION_EXAMPLE = "io.github.mrramdn.sevendy.EXAMPLE"
        private const val ACTION_NOTE = "io.github.mrramdn.sevendy.NOTE"

        /** Makes what the activity and the fragment that shows it need. */
        val MODELS = viewModelFactory {
            initializer { SheetViewModel(AppOutside(this[APPLICATION_KEY] as SevendyApp)) }
            initializer { AgendaViewModel(this[APPLICATION_KEY] as SevendyApp) }
        }

        /** Reads what was copied. */
        fun paste(context: Context) = Intent(context, SheetActivity::class.java).setAction(ACTION_PASTE)

        /** Shows an example, without sending anything. */
        fun example(context: Context) = Intent(context, SheetActivity::class.java).setAction(ACTION_EXAMPLE)

        /** Reads a note of the user. */
        fun note(context: Context, note: Note) = Intent(context, SheetActivity::class.java)
            .setAction(ACTION_NOTE)
            .putExtra(Intent.EXTRA_TEXT, note.asMessage)
            .putExtra(WRITTEN_ON, note.date.toString())

        /** Reads a picture and the text that belongs to it, in the same way as one that another app shares. */
        fun picture(context: Context, picture: Uri, caption: String = "") = Intent(context, SheetActivity::class.java)
            .setAction(Intent.ACTION_SEND)
            .setType("image/*")
            .putExtra(Intent.EXTRA_STREAM, picture)
            .putExtra(Intent.EXTRA_TEXT, caption)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
