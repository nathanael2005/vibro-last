package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.util.processAdImageUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ImageUtilsInstrumentedTest {

    @Test
    fun processAdImageUri_rejectsTinyImages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "tiny_test.jpg")
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        val result = processAdImageUri(context, Uri.fromFile(file), minDimensionPx = 480)
        assertTrue("Expected failure for 200x200 image", result.isFailure)
        file.delete()
    }

    @Test
    fun processAdImageUri_rotatesExifAndOutputsWebp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "exif_rot90.jpg")
        val bmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.GREEN)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        val exif = ExifInterface(file.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.saveAttributes()

        val result = processAdImageUri(context, Uri.fromFile(file), minDimensionPx = 480)
        assertTrue("Expected success for 800x600 image", result.isSuccess)
        val processed = result.getOrThrow()
        assertTrue("Expected portrait height > width after 90deg EXIF rotation", processed.height > processed.width)
        assertTrue(processed.thumbBytes.isNotEmpty())
        assertTrue(processed.fullBytes.isNotEmpty())
        assertEquals(16, processed.dhash.length)

        file.delete()
        File(processed.localThumbPath).delete()
        File(processed.localFullPath).delete()
    }
}
