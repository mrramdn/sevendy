package io.github.mrramdn.sevendy.form

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.TopBar
import io.github.mrramdn.sevendy.ui.hasLargeText
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.whileSeen

/** The one form for everything: an event, a class, an exam, a deadline. */
class FormActivity : IndonesianActivity(R.layout.form_activity) {

    private val model: FormViewModel by viewModels {
        viewModelFactory {
            initializer { FormViewModel(application, createSavedStateHandle(), FormContract.requestOf(intent)) }
        }
    }

    private lateinit var fields: FormFields
    private lateinit var save: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val request = model.request
        findViewById<View>(R.id.form_screen).keepClearOfBars(top = true, bottom = true, keyboard = true)
        findViewById<TopBar>(R.id.form_top).show(getString(request.title))
        // A screen reader says the title of a screen that opens, so it hears that the one before is saved.
        title = listOf(request.notice, getString(request.title)).filter { it.isNotEmpty() }.joinToString(". ")

        fields = FormFields(findViewById(R.id.form_screen), model, FormPickers(this, model))
        MessageTray(findViewById(R.id.form_message_tray), model)
        val notice = findViewById<TextView>(R.id.form_notice)
        notice.text = request.notice
        notice.isVisible = request.notice.isNotEmpty()
        findViewById<View>(R.id.form_agenda).isVisible = request.offersAgenda
        findViewById<View>(R.id.form_open_agenda).setOnClickListener {
            if (model.isChanged) askToLeave(isToAgenda = true) else leave(isToAgenda = true)
        }
        setUpButtons(request)
        // From the start on: one that is switched on later would go before the keyboard, which then stays open.
        onBackPressedDispatcher.addCallback(this) {
            if (model.isChanged) askToLeave(isToAgenda = false) else finish()
        }

        whileSeen(model.shown) { shown ->
            fields.show(shown)
            save.text = saveText(shown.form)
        }
        whileSeen(model.courses) { fields.suggest(it) }
    }

    private fun setUpButtons(request: FormRequest) {
        save = findViewById(R.id.form_save)
        save.setOnClickListener { finishWith(FormEnd.SAVE) }

        val saveAndMore = findViewById<View>(R.id.form_save_and_more)
        saveAndMore.isVisible = request.hasMore
        saveAndMore.setOnClickListener { finishWith(FormEnd.SAVE_AND_MORE) }
        if (request.hasMore && hasLargeText) makeRoomForKeyboard(saveAndMore)

        val delete = findViewById<MaterialButton>(R.id.form_delete)
        delete.isVisible = request.delete != null
        request.delete?.let { delete.setText(it) }
        delete.setOnClickListener { giveBack(request.form, FormEnd.DELETE) }
    }

    /** Two large buttons and the keyboard would leave no room for the field that is typed in. */
    private fun makeRoomForKeyboard(button: View) {
        ViewCompat.setOnApplyWindowInsetsListener(button) { _, insets ->
            button.isVisible = !insets.isVisible(WindowInsetsCompat.Type.ime())
            insets
        }
    }

    /** "Simpan 2 kelas" when a new class is held on two days, because each of them becomes one. */
    private fun saveText(form: EventForm): String {
        val count = form.weekdays.size
        return when {
            !form.comesBack || count < 2 -> getString(model.request.save)
            form.kind == Kind.CLASS -> getString(R.string.form_save_classes, count)
            else -> getString(R.string.form_save_entries, count)
        }
    }

    private fun finishWith(end: FormEnd) {
        val mistake = model.check()
        if (mistake == null) giveBack(model.form, end) else fields.goTo(mistake)
    }

    private fun giveBack(form: EventForm, end: FormEnd) {
        setResult(RESULT_OK, FormContract.resultOf(FormResult(form, end, opened = model.request.form)))
        finish()
    }

    private fun askToLeave(isToAgenda: Boolean) {
        if (supportFragmentManager.findFragmentByTag(LeaveDialog.TAG) != null) return
        LeaveDialog.of(isToAgenda).showNow(supportFragmentManager, LeaveDialog.TAG)
    }

    /** Without saving anything. */
    fun leave(isToAgenda: Boolean) =
        if (isToAgenda) giveBack(model.request.form, FormEnd.SHOW_AGENDA) else finish()
}
