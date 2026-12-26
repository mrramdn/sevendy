package io.github.mrramdn.sevendy

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class IconTest {

    @Test
    fun `the icon of the app, round and in the colours of the wallpaper as well`() {
        val context = RuntimeEnvironment.getApplication()
        val icon = ContextCompat.getDrawable(context, R.mipmap.ic_launcher) as AdaptiveIconDrawable
        assertNotNull(icon.monochrome)

        val picture = createBitmap(900, 300)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.rgb(200, 205, 215))
        listOf(icon.foreground, icon.monochrome).forEachIndexed { index, layer ->
            val left = 20f + index * 300
            canvas.save()
            canvas.clipPath(Path().apply { addCircle(left + 130, 150f, 130f, Path.Direction.CW) })
            canvas.drawColor(if (index == 0) context.getColor(R.color.launcher_background) else Color.rgb(60, 70, 120))
            // The launcher shows the inner two thirds of the 108 dp.
            layer?.setBounds((left - 65).toInt(), -45, (left + 325).toInt(), 345)
            layer?.draw(canvas)
            canvas.restore()
        }
        val small = checkNotNull(ContextCompat.getDrawable(context, R.drawable.ic_notification))
        small.setTint(Color.BLACK)
        small.setBounds(640, 60, 840, 260)
        small.draw(canvas)
        val file = File("build/pictures").apply { mkdirs() }.resolve("icon.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
