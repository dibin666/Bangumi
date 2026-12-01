package soko.ekibun.bangumi

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import soko.ekibun.bangumi.api.bangumi.bean.MonoDetail
import soko.ekibun.bangumi.api.bangumi.bean.PmItem
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.ui.group.GroupActivity
import soko.ekibun.bangumi.ui.mono.MonoActivity
import soko.ekibun.bangumi.ui.notify.NotifyActivity
import soko.ekibun.bangumi.ui.pm.PmActivity
import soko.ekibun.bangumi.ui.pm.PmDetailActivity
import soko.ekibun.bangumi.ui.setting.SettingsActivity
import soko.ekibun.bangumi.ui.subject.SubjectSubActivity
import soko.ekibun.bangumi.ui.topic.PhotoPagerAdapter
import soko.ekibun.bangumi.ui.user.UserActivity
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.view.DragPhotoView
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class EmulatorE2ETest {

    private fun <T : Activity> launchSync(intent: Intent): T {
        val inst = InstrumentationRegistry.getInstrumentation()
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        @Suppress("UNCHECKED_CAST")
        val activity = inst.startActivitySync(intent) as T
        inst.waitForIdleSync()
        return activity
    }

    @Test
    fun testAllNativePagesLaunchWithoutCrashOnApi34() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val intents = listOf(
            NotifyActivity.parseIntent(ctx, unreadOnly = false),
            NotifyActivity.parseIntent(ctx, unreadOnly = true),
            PmActivity.parseIntent(ctx, PmItem.BOX_INBOX),
            PmActivity.parseIntent(ctx, PmItem.BOX_OUTBOX),
            PmDetailActivity.parseIntent(ctx, "https://bgm.tv/pm/conversation/1.chii", "TestPeer"),
            UserActivity.parseIntent(ctx, "sai", UserActivity.TAB_TIMELINE),
            UserActivity.parseIntent(ctx, "sai", UserActivity.TAB_COLLECTION, Subject.TYPE_ANIME, "do"),
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_CHARACTER, 1),
            GroupActivity.parseIntent(ctx, "boring"),
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_BOARD, 8),
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_CHARACTERS, 8),
            SubjectSubActivity.parseTagIntent(ctx, Subject.TYPE_ANIME, "原创")
        )
        intents.forEach { intent ->
            val act = launchSync<BaseActivity>(intent)
            assertNotNull("Activity should launch: ${intent.component}", act)
            assertFalse("Page ${act.javaClass.simpleName} should allow native predictive back", act.shouldInterceptBack())
            InstrumentationRegistry.getInstrumentation().runOnMainSync { act.finish() }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    @Test
    fun testSettingsSubPageAllowsNativePredictiveBack() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val root = launchSync<SettingsActivity>(Intent(ctx, SettingsActivity::class.java))
        assertFalse("Settings root must not intercept back", root.shouldInterceptBack())

        val subIntent = Intent(ctx, SettingsActivity::class.java).apply {
            putExtra(SettingsActivity.EXTRA_PREF_SCREEN_KEY, "pref_miscellaneous")
            putExtra(SettingsActivity.EXTRA_PREF_SCREEN_TITLE, "杂项")
        }
        val sub = launchSync<SettingsActivity>(subIntent)
        assertFalse("Settings sub-page must not intercept back", sub.shouldInterceptBack())
        assertEquals("杂项", sub.title.toString())

        inst.runOnMainSync {
            sub.finish()
            root.finish()
        }
        inst.waitForIdleSync()
    }

    @Test
    fun testPhotoViewerPredictiveBackDoesNotShrinkMask() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        assertTrue("Expected Android 14+ emulator (API >= 34)", Build.VERSION.SDK_INT >= 34)

        val outDir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        var savedCount = 0

        inst.runOnMainSync {
            val themedCtx = androidx.appcompat.view.ContextThemeWrapper(ctx, R.style.AppTheme)
            // Create a landscape colored photo (400x260) on a 720x1280 viewport
            val photoBmp = Bitmap.createBitmap(400, 260, Bitmap.Config.ARGB_8888)
            val pc = Canvas(photoBmp)
            pc.drawColor(Color.rgb(235, 95, 115))
            val borderPaint = android.graphics.Paint().apply {
                color = Color.WHITE
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 12f
            }
            pc.drawRect(6f, 6f, 394f, 254f, borderPaint)
            val drawable = BitmapDrawable(themedCtx.resources, photoBmp)

            val photoView = DragPhotoView(themedCtx)
            photoView.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY)
            )
            photoView.layout(0, 0, 720, 1280)
            photoView.updateDrawable(drawable)

            fun renderComposite(filename: String): Bitmap {
                val out = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                // Simulated underlying comment page (light gray + mock text bars)
                c.drawColor(Color.rgb(245, 245, 248))
                val barPaint = android.graphics.Paint().apply { color = Color.rgb(210, 210, 220) }
                for (y in 80 until 1220 step 90) {
                    c.drawRect(40f, y.toFloat(), 680f, (y + 42).toFloat(), barPaint)
                }
                photoView.draw(c)
                FileOutputStream(File(outDir, filename)).use { fos ->
                    out.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
                savedCount++
                return out
            }

            renderComposite("photo_00_normal.png")

            photoView.startPredictiveBack()
            photoView.updatePredictiveBack(0.45f, isLeftEdge = true)
            val midBmp = renderComposite("photo_01_mid_back.png")

            // Verify outer corner and inner non-photo margin have identical uniform faded backdrop
            // (proves there is NO shrunk rectangular black mask box floating over the screen!)
            val outerCorner = midBmp.getPixel(5, 5)
            val innerTopMargin = midBmp.getPixel(120, 15)
            assertEquals("Backdrop must be uniform edge-to-edge without a shrunk box", outerCorner, innerTopMargin)
            // Verify view itself is untouched (only internal canvas transform is used)
            assertEquals(1f, photoView.scaleX, 0.001f)
            assertEquals(1f, photoView.scaleY, 0.001f)
            assertEquals(1f, photoView.alpha, 0.001f)

            photoView.updatePredictiveBack(0.80f, isLeftEdge = true)
            renderComposite("photo_02_late_back.png")

            photoView.cancelPredictiveBack()
            photoView.finishPredictiveBack()
        }
        assertEquals(3, savedCount)
    }
}
