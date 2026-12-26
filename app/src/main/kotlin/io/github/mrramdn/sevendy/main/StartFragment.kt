package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import androidx.annotation.IdRes
import androidx.fragment.app.Fragment
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.settings.SettingsActivity
import io.github.mrramdn.sevendy.sheet.SheetActivity

/** What there is to do as long as the agenda is empty: bring in the timetable, or put a backup back. */
class StartFragment : Fragment(R.layout.fragment_start) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val screen = requireActivity() as MainActivity
        view.onTap(R.id.start_picture) { screen.pickPicture() }
        view.onTap(R.id.start_paste) { screen.open(SheetActivity.paste(screen)) }
        view.onTap(R.id.start_write) { screen.write(EventForm(kind = Kind.CLASS, isWeekly = true)) }
        view.onTap(R.id.start_example) { screen.open(SheetActivity.example(screen)) }
        view.onTap(R.id.start_restore) { screen.open(SettingsActivity.restore(screen)) }
    }

    private fun View.onTap(@IdRes id: Int, act: () -> Unit) {
        findViewById<View>(id).setOnClickListener { act() }
    }
}
