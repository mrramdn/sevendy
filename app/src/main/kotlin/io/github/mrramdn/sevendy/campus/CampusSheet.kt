package io.github.mrramdn.sevendy.campus

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.form.makeRoomForLabel
import io.github.mrramdn.sevendy.ui.BottomSheet
import io.github.mrramdn.sevendy.ui.PermissionAnswer
import io.github.mrramdn.sevendy.ui.PermissionQuestion
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.whileSeen

/** Asks where the campus is, and then for the permission to look how far away it is while the app is closed. */
class CampusSheet : BottomSheet(R.layout.campus_sheet) {

    private val model: CampusViewModel by viewModels()
    private val screens = ScreenOpener(this, ::requireView)

    private val location = PermissionQuestion(this, ::requireActivity, ACCESS_COARSE_LOCATION) { answer ->
        when {
            step() != CampusStep.FIND -> showStep()
            answer == PermissionAnswer.ALLOWED -> model.findHere()
            else -> model.locationRefused()
        }
        if (answer == PermissionAnswer.NOT_ASKED) openPhoneSettings()
    }

    @SuppressLint("InlinedApi") // Before Android 10 nextStep never comes to the question for this one.
    private val always = PermissionQuestion(this, ::requireActivity, ACCESS_BACKGROUND_LOCATION) { answer ->
        if (answer == PermissionAnswer.NOT_ASKED) openPhoneSettings() else showStep()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        keepClearOfKeyboard(view)
        view.onTap(R.id.campus_close) { dismiss() }
        view.onTap(R.id.campus_here) { location.ask() }
        view.onTap(R.id.campus_use) {
            model.useChosen()
            tellChanged()
            showStep()
        }
        view.onTap(R.id.campus_later) { dismiss() }
        view.onTap(R.id.campus_off) {
            model.switchOff()
            tellChanged()
            dismiss()
        }
        view.findViewById<TextInputLayout>(R.id.campus_field).makeRoomForLabel()
        val words: EditText = view.findViewById(R.id.campus_words)
        words.setOnEditorActionListener { _, action, _ ->
            // An enter key on a real keyboard comes in as an action of its own.
            val isSearch = action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_NULL
            if (isSearch) search(words)
            isSearch
        }
        view.onTap(R.id.campus_search) { search(words) }
        viewLifecycleOwner.whileSeen(model.search) { show(it) }
    }

    /** The results stand where the keyboard was. */
    private fun search(words: EditText) {
        ViewCompat.getWindowInsetsController(words)?.hide(WindowInsetsCompat.Type.ime())
        model.find(words.text.toString())
    }

    /** The sheet itself already stays clear of the bars of the phone. */
    private fun keepClearOfKeyboard(view: View) {
        @Suppress("DEPRECATION") // Before Android 11 this is what tells the app how high the keyboard is.
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            view.updatePadding(bottom = maxOf(keyboard - bars, 0))
            insets
        }
    }

    /** The user can also come back from the settings of the phone, with the permission. */
    override fun onResume() {
        super.onResume()
        model.goOnIfAllowed()
        showStep()
    }

    private fun step(): CampusStep {
        val app = requireContext().applicationContext as SevendyApp
        return nextStep(
            hasCampus = app.choices.campus != null,
            isAllowed = Whereabouts.isAllowed(app),
            isAllowedInBackground = Whereabouts.isAllowedInBackground(app),
            android = Build.VERSION.SDK_INT,
        )
    }

    private fun showStep() {
        val view = requireView()
        val step = step()
        if (step == CampusStep.DONE) {
            dismiss()
            return
        }
        view.findViewById<View>(R.id.campus_find).isVisible = step == CampusStep.FIND
        view.findViewById<View>(R.id.campus_allow).isVisible = step != CampusStep.FIND
        view.findViewById<TextView>(R.id.campus_title)
            .setText(if (step == CampusStep.FIND) R.string.campus_title else R.string.campus_allow_title)
        if (step != CampusStep.FIND) showQuestion(view, step)
    }

    @SuppressLint("NewApi") // The last step only comes from Android 11 on.
    private fun showQuestion(view: View, step: CampusStep) {
        val how: TextView = view.findViewById(R.id.campus_allow_how)
        val button: MaterialButton = view.findViewById(R.id.campus_allow_button)
        how.text = when (step) {
            CampusStep.ALLOW_LOCATION -> getString(R.string.campus_allow_roughly)
            CampusStep.ALLOW_ALWAYS_IN_QUESTION -> getString(R.string.campus_allow_in_question)
            else -> {
                // The words on the page itself. The language of the phone is that of the app and not of this screen.
                // Empty when Android cannot find them.
                val words = requireContext().applicationContext.packageManager.backgroundPermissionOptionLabel
                getString(R.string.campus_allow_in_settings, words.ifEmpty { getString(R.string.campus_always) })
            }
        }
        button.setText(
            if (step == CampusStep.ALLOW_ALWAYS_IN_SETTINGS) R.string.campus_open_settings else R.string.campus_allow,
        )
        button.setOnClickListener { if (step == CampusStep.ALLOW_LOCATION) location.ask() else always.ask() }
    }

    private fun show(search: CampusSearch) {
        val view = requireView()
        view.findViewById<View>(R.id.campus_looking).isVisible = search.isLooking
        val problem: TextView = view.findViewById(R.id.campus_problem)
        problem.isVisible = search.problem != null
        problem.text = search.problem?.let { getString(it) }
        showPlaces(view.findViewById(R.id.campus_places), search)
        val use: View = view.findViewById(R.id.campus_use)
        use.isVisible = search.found.isNotEmpty()
        use.isEnabled = search.chosen != null
    }

    /** The rows stay when only the choice changes, so that a screen reader stays where it is. */
    private fun showPlaces(list: ViewGroup, search: CampusSearch) {
        if (list.tag != search.found) {
            list.tag = search.found
            list.removeAllViews()
            for (place in search.found) {
                list.addView(rowOf(place, list))
            }
        }
        search.found.forEachIndexed { index, place -> list.getChildAt(index).isSelected = place == search.chosen }
    }

    private fun rowOf(place: Place, list: ViewGroup): View {
        val row = LayoutInflater.from(list.context).inflate(R.layout.campus_place, list, false)
        row.findViewById<TextView>(R.id.campus_place_name).text = place.name
        val address: TextView = row.findViewById(R.id.campus_place_address)
        address.text = place.address
        address.isVisible = place.address.isNotEmpty()
        row.setOnClickListener { model.choose(place) }
        return row
    }

    private fun openPhoneSettings() = screens.open {
        startActivity(PermissionQuestion.settings(requireContext()))
    }

    private fun tellChanged() = parentFragmentManager.setFragmentResult(CHANGED, bundleOf())

    private fun View.onTap(@IdRes id: Int, act: () -> Unit) {
        findViewById<View>(id).setOnClickListener { act() }
    }

    companion object {
        /** The result for the screen below: how it stands with the campus has changed. */
        const val CHANGED = "campus_changed"
    }
}
