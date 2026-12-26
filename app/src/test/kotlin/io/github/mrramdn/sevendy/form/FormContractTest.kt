package io.github.mrramdn.sevendy.form

import android.app.Activity
import io.github.mrramdn.sevendy.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID")
class FormContractTest {

    private val app = RuntimeEnvironment.getApplication()
    private val contract = FormContract()

    @Test
    fun `everything the form is opened with arrives`() {
        val simple = FormRequest(meeting)
        val full = FormRequest(
            form = exam, title = R.string.edit_exam, weekly = Weekly.SESSION, isNew = false, hasMore = true,
            message = "ujian praktikum Jarkom", offersAgenda = true, notice = "Basis Data tersimpan", minutes = 100,
            entryId = -7, classId = 3, save = R.string.sheet_apply, delete = R.string.delete_exam,
            typed = meeting,
        )
        for (request in listOf(simple, full)) {
            assertEquals(request, FormContract.requestOf(contract.createIntent(app, request)))
        }
    }

    @Test
    fun `everything that was filled in comes back`() {
        val result = FormResult(twoClasses, FormEnd.SAVE_AND_MORE, opened = newClass.form)
        assertEquals(result, contract.parseResult(Activity.RESULT_OK, FormContract.resultOf(result)))
    }

    @Test
    fun `whoever leaves the form changes nothing`() {
        assertNull(contract.parseResult(Activity.RESULT_CANCELED, null))
    }

    @Test
    fun `the next class is of the same kind, takes as long, and is empty otherwise`() {
        val next = FormRequest.after(twoClasses, app)

        assertEquals(newClass.form, next.form)
        assertEquals(100, next.minutes)
        assertEquals("“Kalkulus” tersimpan", next.notice)
    }
}
