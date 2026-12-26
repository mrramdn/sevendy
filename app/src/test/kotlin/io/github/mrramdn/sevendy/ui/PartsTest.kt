package io.github.mrramdn.sevendy.ui

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.line
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.settings.PrivacyActivity
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The parts that the screens are made of, on one sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h1000dp-xhdpi", application = Application::class)
class PartsTest {

    @Test
    fun `in the light`() = draw("parts-light")

    @Test
    @Config(qualifiers = "+night")
    fun `in the dark`() = draw("parts-dark")

    @Test
    @Config(qualifiers = "+h1500dp")
    fun `with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        draw("parts-large")
    }

    private fun draw(name: String) {
        val activity = Robolectric.buildActivity(PrivacyActivity::class.java).setup().get()
        val sheet = LinearLayout(activity)
        sheet.orientation = LinearLayout.VERTICAL
        sheet.addView(TopBar(activity).apply { show("Jadwal kuliah") })
        for ((look, title) in LOOKS) {
            sheet.add(BlockView(activity).apply { show(EVENT.copy(title = title).line().text(), look, color = 1) })
        }
        sheet.add(message(activity))
        sheet.add(ChoiceGroup(activity).apply { show(listOf("Jumat 8", "Jumat 15"), chosen = 0) {} })
        sheet.add(ChipGroup(activity).apply {
            for (kind in listOf("Acara", "Kelas", "Ujian", "Tugas")) {
                addView(Chip(activity).apply { text = kind; isCheckable = true; isChecked = kind == "Kelas" })
            }
        })
        activity.setContentView(sheet)
        Pictures.save(activity, name)
    }

    private fun message(activity: AppCompatActivity) = MessageView(activity).apply {
        val message = "Ujian praktikum Jarkom hari Jumat jam 10 sampai 12 di Lab 3B, bawa laptop dan KTM ya"
        fun mark(words: String, isSure: Boolean = true): MarkedWords {
            val from = message.indexOf(words)
            return MarkedWords(from until from + words.length, color = 2, isSure)
        }
        setTextAppearance(R.style.Text_Sevendy_Message)
        show(message, listOf(mark("Ujian praktikum Jarkom"), mark("Jumat", isSure = false), mark("jam 10 sampai 12")))
    }

    private fun LinearLayout.add(view: View) {
        val place = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        place.setMargins(32, 8, 32, 8)
        addView(view, place)
    }

    private companion object {
        val EVENT = Event(
            title = "", date = LocalDate.of(2027, 1, 4), start = LocalTime.of(13, 0), end = LocalTime.of(14, 40),
            place = "Ruang 401",
        )
        val LOOKS = listOf(
            Look.QUIET to "Seperti setiap minggu", Look.STRONG to "Perlu perhatian", Look.PAST to "Sudah lewat",
            Look.OFF to "Batal atau pindah", Look.UNSURE to "Belum pasti",
        )
    }
}
