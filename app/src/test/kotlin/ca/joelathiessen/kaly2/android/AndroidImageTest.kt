package ca.joelathiessen.kaly2.android

import android.graphics.Bitmap
import ca.joelathiessen.util.image.Color
import ca.joelathiessen.util.image.android.AndroidImage
import ca.joelathiessen.util.image.jvm.JVMImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class AndroidImageTest {
    private fun colorOf(pixel: Int): Color {
        val bitmap = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888)
        bitmap.setPixel(2, 1, pixel)
        val image = AndroidImage(bitmap)
        assertEquals(3, image.width)
        assertEquals(2, image.height)
        return image.getColor(2, 1)
    }

    @Test
    fun readsTheColorsMapsUse() {
        assertEquals(Color.RED, colorOf(0xFFFF0000.toInt()))
        assertEquals(Color.GREEN, colorOf(0xFF00FF00.toInt()))
        assertEquals(Color.BLUE, colorOf(0xFF0000FF.toInt()))
        assertEquals(Color.BLACK, colorOf(0xFF000000.toInt()))
        assertEquals(Color.WHITE, colorOf(0xFFFFFFFF.toInt()))
        assertEquals(Color.OTHER, colorOf(0xFF808080.toInt()))
    }

    @Test
    fun allowsColorsThatAreSlightlyOff() {
        assertEquals("49 off", Color.BLACK, colorOf(0xFF101011.toInt()))
        assertEquals("50 off", Color.OTHER, colorOf(0xFF101012.toInt()))
    }

    @Test
    fun theAppHasTheSameRoomAsTheServer() {
        val onAndroid = AppModule().provideMapImage()
        val onServer = JVMImage("/images/squareFIlled.png")

        assertEquals(onServer.width, onAndroid.width)
        for (x in 0 until onServer.width step 3) {
            for (y in 0 until onServer.height step 3) {
                assertEquals("wall at $x, $y", onServer.getColor(x, y) == Color.BLACK, onAndroid.getColor(x, y) == Color.BLACK)
            }
        }
    }
}
