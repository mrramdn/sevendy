package io.github.mrramdn.sevendy.form

import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Kind

/** "Ubah tugas": what stands above the form for something of this kind that is there already. */
@get:StringRes
val Kind.changeWords: Int
    get() = when (this) {
        Kind.CLASS -> R.string.edit_class
        Kind.EXAM -> R.string.edit_exam
        Kind.DEADLINE -> R.string.edit_task
        Kind.MEETING, Kind.OTHER -> R.string.edit_event
    }

/** "Hapus tugas", for one entry. A class of every week has words of its own. */
@get:StringRes
val Kind.deleteWords: Int
    get() = when (this) {
        Kind.CLASS -> R.string.delete_class
        Kind.EXAM -> R.string.delete_exam
        Kind.DEADLINE -> R.string.delete_task
        Kind.MEETING, Kind.OTHER -> R.string.delete_event
    }
