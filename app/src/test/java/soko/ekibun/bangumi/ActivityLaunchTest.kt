package soko.ekibun.bangumi

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import soko.ekibun.bangumi.api.bangumi.bean.MonoDetail
import soko.ekibun.bangumi.api.bangumi.bean.NotifyItem
import soko.ekibun.bangumi.api.bangumi.bean.PmItem
import soko.ekibun.bangumi.api.bangumi.bean.Subject
import soko.ekibun.bangumi.api.bangumi.bean.UserInfo
import soko.ekibun.bangumi.ui.group.GroupActivity
import soko.ekibun.bangumi.ui.main.MainActivity
import soko.ekibun.bangumi.ui.mono.MonoActivity
import soko.ekibun.bangumi.ui.notify.NotifyActivity
import soko.ekibun.bangumi.ui.pm.PmActivity
import soko.ekibun.bangumi.ui.pm.PmDetailActivity
import soko.ekibun.bangumi.ui.setting.SettingsActivity
import soko.ekibun.bangumi.ui.subject.SubjectSubActivity
import soko.ekibun.bangumi.ui.user.UserActivity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = App::class)
class ActivityLaunchTest {

    private fun <T : Activity> launchAndLayout(clazz: Class<T>, intent: Intent): T {
        val controller = Robolectric.buildActivity(clazz, intent).create().start().resume().visible()
        val activity = controller.get()
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 1920)
        assertNotNull(decor)
        return activity
    }

    @Test
    fun testLaunchNotifyActivityUnreadAndAll() {
        val ctx = RuntimeEnvironment.application
        val a1 = launchAndLayout(NotifyActivity::class.java, NotifyActivity.parseIntent(ctx, unreadOnly = true))
        val rv = RecyclerView(a1).apply { layoutManager = LinearLayoutManager(a1) }
        val adapter = NotifyActivity.NotifyAdapter(
            mutableListOf(
                NotifyItem(
                    id = "1",
                    user = UserInfo(id = 1, username = "test", nickname = "TestUser"),
                    title = "Topic Title",
                    href = "https://bgm.tv/group/topic/1",
                    message = "回复了你的话题 ",
                    message2 = "",
                    isUnread = true
                )
            )
        )
        rv.adapter = adapter
        val parent = FrameLayout(a1)
        val vh = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(vh, 0)

        launchAndLayout(NotifyActivity::class.java, NotifyActivity.parseIntent(ctx, unreadOnly = false))
    }

    @Test
    fun testLaunchPmActivityInboxAndOutbox() {
        val ctx = RuntimeEnvironment.application
        val a1 = launchAndLayout(PmActivity::class.java, PmActivity.parseIntent(ctx, PmItem.BOX_INBOX))
        val adapter = PmActivity.PmAdapter(
            mutableListOf(
                PmItem(
                    id = "1",
                    title = "Hello",
                    content = "Body preview",
                    user = UserInfo(id = 2, username = "peer", nickname = "Peer"),
                    time = "2026-12-01",
                    isNew = true,
                    url = "https://bgm.tv/pm/conversation/1.chii"
                )
            )
        )
        val parent = FrameLayout(a1)
        val vh = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(vh, 0)

        launchAndLayout(PmActivity::class.java, PmActivity.parseIntent(ctx, PmItem.BOX_OUTBOX))
    }

    @Test
    fun testLaunchPmDetailActivity() {
        val ctx = RuntimeEnvironment.application
        val a1 = launchAndLayout(
            PmDetailActivity::class.java,
            PmDetailActivity.parseIntent(ctx, "https://bgm.tv/pm/conversation/1.chii", "Peer")
        )
        val adapter = PmDetailActivity.PmMessageAdapter(
            mutableListOf(
                PmItem.PmMessage(isLabel = true, labelText = "Subject Line"),
                PmItem.PmMessage(
                    user = UserInfo(id = 2, username = "peer", nickname = "Peer"),
                    contentHtml = "Hello <b>world</b>",
                    time = "2026-12-01",
                    isSelf = false
                )
            )
        )
        val parent = FrameLayout(a1)
        val vh0 = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(vh0, 0)
        val vh1 = adapter.onCreateViewHolder(parent, adapter.getItemViewType(1))
        adapter.onBindViewHolder(vh1, 1)

        launchAndLayout(
            PmDetailActivity::class.java,
            PmDetailActivity.parseComposeIntent(ctx, "12345", "Peer")
        )
    }

    @Test
    fun testLaunchUserActivity() {
        val ctx = RuntimeEnvironment.application
        launchAndLayout(UserActivity::class.java, UserActivity.parseIntent(ctx, "sai", UserActivity.TAB_TIMELINE))
        launchAndLayout(
            UserActivity::class.java,
            UserActivity.parseIntent(ctx, "sai", UserActivity.TAB_COLLECTION, Subject.TYPE_ANIME, "do")
        )
    }

    @Test
    fun testLaunchMonoActivity() {
        val ctx = RuntimeEnvironment.application
        val a1 = launchAndLayout(
            MonoActivity::class.java,
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_CHARACTER, 1)
        )
        val adapter = MonoActivity.MonoWorkAdapter(
            mutableListOf(
                MonoDetail.MonoWork(
                    subject = Subject(id = 1, name = "Orig", name_cn = "中文名"),
                    role = "主角"
                )
            )
        )
        val parent = FrameLayout(a1)
        val vh = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(vh, 0)

        launchAndLayout(
            MonoActivity::class.java,
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_PERSON, 1)
        )
    }

    @Test
    fun testLaunchGroupActivity() {
        val ctx = RuntimeEnvironment.application
        launchAndLayout(GroupActivity::class.java, GroupActivity.parseIntent(ctx, "boring"))
    }

    @Test
    fun testLaunchSubjectSubActivityAllModes() {
        val ctx = RuntimeEnvironment.application
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_BOARD, 1)
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_REVIEWS, 1)
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_CHARACTERS, 1)
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_PERSONS, 1)
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseSubjectSubIntent(ctx, SubjectSubActivity.MODE_COLLECTIONS, 1, "collections", false)
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseTagIntent(ctx, Subject.TYPE_ANIME, "原创")
        )
        launchAndLayout(
            SubjectSubActivity::class.java,
            SubjectSubActivity.parseIndexIntent(ctx, 1)
        )
    }

    @Test
    fun testLaunchSettingsAndSubScreens() {
        val ctx = RuntimeEnvironment.application
        val root = launchAndLayout(SettingsActivity::class.java, Intent(ctx, SettingsActivity::class.java))
        org.junit.Assert.assertFalse(root.shouldInterceptBack())

        listOf(
            "pref_calendar" to "时间表",
            "pref_miscellaneous" to "杂项",
            "pref_plugin" to "插件",
            "pref_about" to "关于"
        ).forEach { (key, titleText) ->
            val subIntent = Intent(ctx, SettingsActivity::class.java).apply {
                putExtra(SettingsActivity.EXTRA_PREF_SCREEN_KEY, key)
                putExtra(SettingsActivity.EXTRA_PREF_SCREEN_TITLE, titleText)
            }
            val sub = launchAndLayout(SettingsActivity::class.java, subIntent)
            org.junit.Assert.assertFalse("Settings sub-page $key must not intercept back", sub.shouldInterceptBack())
            org.junit.Assert.assertEquals(titleText, sub.title.toString())
        }
    }

    @Test
    fun testLaunchMainAndOtherCoreActivities() {
        val ctx = RuntimeEnvironment.application
        launchAndLayout(MainActivity::class.java, Intent(ctx, MainActivity::class.java))
        launchAndLayout(
            soko.ekibun.bangumi.ui.search.SearchActivity::class.java,
            Intent(ctx, soko.ekibun.bangumi.ui.search.SearchActivity::class.java)
        )
        launchAndLayout(
            soko.ekibun.bangumi.ui.topic.TopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.TopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.api.bangumi.bean.Topic("ep", 12345),
                0
            )
        )
        launchAndLayout(
            soko.ekibun.bangumi.ui.subject.SubjectActivity::class.java,
            soko.ekibun.bangumi.ui.subject.SubjectActivity.parseIntent(ctx, Subject(12345))
        )
        launchAndLayout(
            soko.ekibun.bangumi.ui.say.SayActivity::class.java,
            soko.ekibun.bangumi.ui.say.SayActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.api.bangumi.bean.Say(1, UserInfo(id = 1, username = "sai", nickname = "Sai"))
            )
        )
    }

    @Test
    fun testDragPhotoViewPredictiveBackDrawsWithoutShrinkingBackdrop() {
        val ctx = RuntimeEnvironment.application
        val activity = launchAndLayout(MainActivity::class.java, Intent(ctx, MainActivity::class.java))
        val photoView = soko.ekibun.bangumi.ui.view.DragPhotoView(activity)
        photoView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        photoView.layout(0, 0, 1080, 1920)
        val bmp = android.graphics.Bitmap.createBitmap(1080, 1920, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        photoView.startPredictiveBack()
        photoView.updatePredictiveBack(0.5f, isLeftEdge = true)
        photoView.draw(canvas)
        photoView.cancelPredictiveBack()
        photoView.finishPredictiveBack()
        // Ensure view itself is not scaled — only internal canvas transform + backdrop alpha are used
        org.junit.Assert.assertEquals(1f, photoView.scaleX, 0.001f)
        org.junit.Assert.assertEquals(1f, photoView.scaleY, 0.001f)
        org.junit.Assert.assertEquals(1f, photoView.alpha, 0.001f)
    }

    @Test
    fun testLaunchLoginActivityAllModes() {
        val ctx = RuntimeEnvironment.application

        val login = launchAndLayout(
            soko.ekibun.bangumi.ui.login.LoginActivity::class.java,
            soko.ekibun.bangumi.ui.login.LoginActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.login.LoginActivity.MODE_LOGIN,
                forAuthResult = true
            )
        )
        org.junit.Assert.assertFalse(login.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.VISIBLE, login.findViewById<View>(R.id.group_password).visibility)
        org.junit.Assert.assertEquals(View.VISIBLE, login.findViewById<View>(R.id.btn_reset_password).visibility)
        org.junit.Assert.assertEquals(View.VISIBLE, login.findViewById<View>(R.id.btn_signup).visibility)
        org.junit.Assert.assertEquals(View.GONE, login.findViewById<View>(R.id.group_signup_extra).visibility)

        val reset = launchAndLayout(
            soko.ekibun.bangumi.ui.login.LoginActivity::class.java,
            soko.ekibun.bangumi.ui.login.LoginActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.login.LoginActivity.MODE_RESET_PASSWORD
            )
        )
        org.junit.Assert.assertFalse(reset.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.GONE, reset.findViewById<View>(R.id.group_password).visibility)
        org.junit.Assert.assertEquals(View.VISIBLE, reset.findViewById<View>(R.id.text_reset_tip).visibility)

        val signup = launchAndLayout(
            soko.ekibun.bangumi.ui.login.LoginActivity::class.java,
            soko.ekibun.bangumi.ui.login.LoginActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.login.LoginActivity.MODE_SIGNUP
            )
        )
        org.junit.Assert.assertFalse(signup.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.VISIBLE, signup.findViewById<View>(R.id.group_password).visibility)
        org.junit.Assert.assertEquals(View.VISIBLE, signup.findViewById<View>(R.id.group_signup_extra).visibility)
    }

    @Test
    fun testLaunchNewTopicActivityAllModes() {
        val ctx = RuntimeEnvironment.application

        val rakuen = launchAndLayout(
            soko.ekibun.bangumi.ui.topic.NewTopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.NewTopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_RAKUEN
            )
        )
        org.junit.Assert.assertFalse(rakuen.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.VISIBLE, rakuen.findViewById<View>(R.id.group_target_picker).visibility)
        val autoInput = rakuen.findViewById<soko.ekibun.bangumi.ui.view.InstantAutoCompleteTextView>(R.id.input_target_autocomplete)
        org.junit.Assert.assertEquals(View.VISIBLE, autoInput.visibility)
        org.junit.Assert.assertTrue("Empty input must still satisfy enoughToFilter so dropdown never flashes shut", autoInput.enoughToFilter())
        org.junit.Assert.assertEquals(View.VISIBLE, rakuen.findViewById<View>(R.id.btn_target_dropdown).visibility)

        val group = launchAndLayout(
            soko.ekibun.bangumi.ui.topic.NewTopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.NewTopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_GROUP,
                "boring",
                "靠谱人生茶话会"
            )
        )
        org.junit.Assert.assertFalse(group.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.GONE, group.findViewById<View>(R.id.group_target_picker).visibility)

        val subject = launchAndLayout(
            soko.ekibun.bangumi.ui.topic.NewTopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.NewTopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.ui.topic.NewTopicActivity.MODE_SUBJECT,
                "266455",
                "水果篮子"
            )
        )
        org.junit.Assert.assertFalse(subject.shouldInterceptBack())
        org.junit.Assert.assertEquals(View.GONE, subject.findViewById<View>(R.id.group_target_picker).visibility)
    }

    @Test
    fun testLaunchGadgetAndTinyGrailActivitiesAndPageIntegrations() {
        val ctx = RuntimeEnvironment.application

        // 1. Gadgets management Activity
        val gadgetAct = launchAndLayout(
            soko.ekibun.bangumi.ui.gadget.GadgetActivity::class.java,
            soko.ekibun.bangumi.ui.gadget.GadgetActivity.parseIntent(ctx)
        )
        org.junit.Assert.assertFalse(gadgetAct.shouldInterceptBack())
        val gadgetAdapter = soko.ekibun.bangumi.ui.gadget.GadgetActivity.GadgetListAdapter({}, {}, { false })
        gadgetAdapter.submitRows(
            listOf(
                soko.ekibun.bangumi.ui.gadget.GadgetActivity.GadgetRow.Header("启用的组件 (1)"),
                soko.ekibun.bangumi.ui.gadget.GadgetActivity.GadgetRow.Item(
                    soko.ekibun.bangumi.api.bangumi.GadgetApi.GadgetItem(
                        id = 1143,
                        title = "TinyGrail Exchange Plugin",
                        description = "小圣杯",
                        enabled = true
                    )
                )
            )
        )
        val parent = FrameLayout(gadgetAct)
        gadgetAdapter.onBindViewHolder(gadgetAdapter.onCreateViewHolder(parent, gadgetAdapter.getItemViewType(0)), 0)
        gadgetAdapter.onBindViewHolder(gadgetAdapter.onCreateViewHolder(parent, gadgetAdapter.getItemViewType(1)), 1)

        // 2. TinyGrail enabled -> verify menu, UserActivity 3rd tab, MonoActivity character card, TopicActivity crt card, TinyGrailActivity
        soko.ekibun.bangumi.model.TinyGrailManager.setManualEnabled(true)

        val tgAct = launchAndLayout(
            soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity::class.java,
            soko.ekibun.bangumi.ui.tinygrail.TinyGrailActivity.parseIntent(ctx)
        )
        org.junit.Assert.assertFalse(tgAct.shouldInterceptBack())

        val mainOn = launchAndLayout(MainActivity::class.java, Intent(ctx, MainActivity::class.java))
        val navView = mainOn.findViewById<com.google.android.material.navigation.NavigationView>(R.id.nav_view)
        org.junit.Assert.assertTrue(navView.menu.findItem(R.id.nav_tinygrail).isVisible)

        val userOn = launchAndLayout(UserActivity::class.java, UserActivity.parseIntent(ctx, "dibin"))
        val userPager = userOn.findViewById<androidx.viewpager.widget.ViewPager>(R.id.item_pager)
        org.junit.Assert.assertEquals(3, userPager.adapter?.count)

        val monoCrtOn = launchAndLayout(
            MonoActivity::class.java,
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_CHARACTER, 1)
        )
        org.junit.Assert.assertEquals(View.VISIBLE, monoCrtOn.findViewById<View>(R.id.mono_tinygrail_container).visibility)

        val monoPrsnOn = launchAndLayout(
            MonoActivity::class.java,
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_PERSON, 1)
        )
        org.junit.Assert.assertEquals(View.GONE, monoPrsnOn.findViewById<View>(R.id.mono_tinygrail_container).visibility)

        val topicCrtOn = launchAndLayout(
            soko.ekibun.bangumi.ui.topic.TopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.TopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.api.bangumi.bean.Topic("crt", 1),
                0
            )
        )
        org.junit.Assert.assertEquals(View.VISIBLE, topicCrtOn.findViewById<View>(R.id.topic_tinygrail_container).visibility)
        org.junit.Assert.assertFalse(
            "Topic list must disable top round corners when TinyGrail card is visible on top",
            topicCrtOn.topicPresenter.topicView.roundBackgroundDecoration.useRoundCorners
        )

        // Settings pref_tinygrail sub-screen
        val tgPrefIntent = Intent(ctx, SettingsActivity::class.java).apply {
            putExtra(SettingsActivity.EXTRA_PREF_SCREEN_KEY, "pref_tinygrail")
            putExtra(SettingsActivity.EXTRA_PREF_SCREEN_TITLE, "小圣杯")
        }
        val tgPrefAct = launchAndLayout(SettingsActivity::class.java, tgPrefIntent)
        org.junit.Assert.assertFalse(tgPrefAct.shouldInterceptBack())

        // 3. TinyGrail disabled -> verify hidden across all pages
        soko.ekibun.bangumi.model.TinyGrailManager.setManualEnabled(false)

        val mainOff = launchAndLayout(MainActivity::class.java, Intent(ctx, MainActivity::class.java))
        val navViewOff = mainOff.findViewById<com.google.android.material.navigation.NavigationView>(R.id.nav_view)
        org.junit.Assert.assertFalse(navViewOff.menu.findItem(R.id.nav_tinygrail).isVisible)

        val userOff = launchAndLayout(UserActivity::class.java, UserActivity.parseIntent(ctx, "dibin"))
        val userPagerOff = userOff.findViewById<androidx.viewpager.widget.ViewPager>(R.id.item_pager)
        org.junit.Assert.assertEquals(2, userPagerOff.adapter?.count)

        val monoCrtOff = launchAndLayout(
            MonoActivity::class.java,
            MonoActivity.parseIntent(ctx, MonoDetail.TYPE_CHARACTER, 1)
        )
        org.junit.Assert.assertEquals(View.GONE, monoCrtOff.findViewById<View>(R.id.mono_tinygrail_container).visibility)

        val topicCrtOff = launchAndLayout(
            soko.ekibun.bangumi.ui.topic.TopicActivity::class.java,
            soko.ekibun.bangumi.ui.topic.TopicActivity.parseIntent(
                ctx,
                soko.ekibun.bangumi.api.bangumi.bean.Topic("crt", 1),
                0
            )
        )
        org.junit.Assert.assertEquals(View.GONE, topicCrtOff.findViewById<View>(R.id.topic_tinygrail_container).visibility)
        org.junit.Assert.assertTrue(
            "Topic list must keep top round corners when TinyGrail card is hidden",
            topicCrtOff.topicPresenter.topicView.roundBackgroundDecoration.useRoundCorners
        )
    }

    @Test
    fun testAppUpdateFileProviderAndInstallerReceiver() {
        val ctx = RuntimeEnvironment.application
        val updatesDir = java.io.File(ctx.cacheDir, "updates").apply { mkdirs() }
        val dummyApk = java.io.File(updatesDir, "bangumi_test.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                ctx,
                "soko.ekibun.bangumi.fileprovider",
                dummyApk
            )
            org.junit.Assert.assertEquals("content", uri.scheme)
            org.junit.Assert.assertTrue(uri.toString().contains("apk_updates/bangumi_test.apk"))

            val host = launchAndLayout(MainActivity::class.java, Intent(ctx, MainActivity::class.java))
            val confirmIntent = Intent("android.content.pm.action.CONFIRM_INSTALL").apply {
                setPackage("com.android.packageinstaller")
            }
            val receiver = soko.ekibun.bangumi.util.AppUpdateInstallerReceiver()
            val pendingBroadcast = Intent(soko.ekibun.bangumi.util.AppUpdateManager.ACTION_INSTALL_RESULT).apply {
                putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION)
                putExtra(Intent.EXTRA_INTENT, confirmIntent)
                putExtra(soko.ekibun.bangumi.util.AppUpdateManager.EXTRA_APK_PATH, dummyApk.absolutePath)
                putExtra(soko.ekibun.bangumi.util.AppUpdateManager.EXTRA_SESSION_ID, 42)
            }
            receiver.onReceive(ctx, pendingBroadcast)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            val launched = org.robolectric.Shadows.shadowOf(host).nextStartedActivity
                ?: org.robolectric.Shadows.shadowOf(ctx).nextStartedActivity
            org.junit.Assert.assertNotNull("Expected confirmation intent to be launched", launched)
            org.junit.Assert.assertEquals("android.content.pm.action.CONFIRM_INSTALL", launched.action)

            val abortBroadcast = Intent(soko.ekibun.bangumi.util.AppUpdateManager.ACTION_INSTALL_RESULT).apply {
                putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED)
            }
            receiver.onReceive(ctx, abortBroadcast)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        } finally {
            dummyApk.delete()
        }
    }
}
