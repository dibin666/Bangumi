package soko.ekibun.bangumi.ui.topic

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.appcompat.app.AlertDialog
import com.bumptech.glide.request.RequestOptions
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.ui.view.DragPhotoView
import soko.ekibun.bangumi.ui.view.FixMultiViewPager
import soko.ekibun.bangumi.util.AppUtil
import soko.ekibun.bangumi.util.GlideUtil

/**
 * 图片浏览页 Adapter
 * @property items List<String>
 * @property thumbs List<Drawable>?
 * @property onDismiss Function0<Unit>
 * @constructor
 */
class PhotoPagerAdapter(private val items: List<String>, private val thumbs: List<Drawable>?, private val onDismiss: () -> Unit) : androidx.viewpager.widget.PagerAdapter() {

    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        val photoView = DragPhotoView(container.context)
        photoView.isEnabled = true

        GlideUtil.loadWithProgress(items[position], photoView,
                RequestOptions().placeholder(thumbs?.getOrNull(position)),
                photoView.circularProgressDrawable) { type, drawable ->
            photoView.circularProgressDrawable.setVisible(type == GlideUtil.TYPE_PLACEHOLDER, false)
            photoView.updateDrawable(drawable)
        }

        photoView.mExitListener = { onDismiss() }
        photoView.mTapListener = { onDismiss() }
        photoView.mLongClickListener = {
            val dialog = AlertDialog.Builder(container.context)
                    .setTitle(items[position])
                    .setItems(arrayOf(container.context.getString(R.string.share)))
                    { _, _ ->
                        AppUtil.shareDrawable(container.context, photoView.drawable ?: return@setItems)
                    }.create()
            dialog.show()
        }
        container.addView(photoView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return photoView
    }

    override fun destroyItem(container: ViewGroup, position: Int, `object`: Any) {
        container.removeView((`object` as? View) ?: return)
    }

    override fun getCount(): Int {
        return items.size
    }

    override fun isViewFromObject(view: View, `object`: Any): Boolean {
        return view === `object`
    }

    companion object {
        private fun findActivity(context: Context): Activity? {
            var ctx: Context? = context
            while (ctx is ContextWrapper) {
                if (ctx is Activity) return ctx
                ctx = ctx.baseContext
            }
            return null
        }

        /**
         * 显示图片浏览对话框（支持 Android 13/14+ 原生预测返回手势）
         * @param view View
         * @param items List<String>
         * @param thumbs List<Drawable>?
         * @param index Int
         */
        @Suppress("DEPRECATION")
        fun showWindow(view: View, items: List<String>, thumbs: List<Drawable>? = null, index: Int = 0) {
            if (items.isEmpty()) return
            val activity = findActivity(view.context)
            if (activity != null && (activity.isFinishing || activity.isDestroyed)) return
            val dialogContext = activity ?: view.context

            val dialog = Dialog(dialogContext, R.style.AppTheme_Dialog)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setCancelable(true)
            dialog.setCanceledOnTouchOutside(true)

            val container = FrameLayout(dialogContext)
            val viewPager = FixMultiViewPager(dialogContext)
            container.addView(
                viewPager,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )

            val dismissSafely = {
                if (dialog.isShowing && (activity == null || (!activity.isFinishing && !activity.isDestroyed))) {
                    try {
                        dialog.dismiss()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }

            viewPager.adapter = PhotoPagerAdapter(items, thumbs) {
                dismissSafely()
            }
            viewPager.currentItem = index.coerceIn(0, items.lastIndex)
            dialog.setContentView(container)

            dialog.window?.let { window ->
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                window.statusBarColor = Color.TRANSPARENT
                window.navigationBarColor = Color.TRANSPARENT
                window.attributes = window.attributes.apply {
                    dimAmount = 0f
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                window.setWindowAnimations(R.style.AppTheme_FadeInOut)
                window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
            }

            var backCallback: Any? = null
            dialog.setOnDismissListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    (backCallback as? OnBackInvokedCallback)?.let { cb ->
                        try {
                            dialog.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
                        } catch (_: Exception) {
                        }
                    }
                    backCallback = null
                }
            }

            dialog.show()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val cb = object : OnBackAnimationCallback {
                    override fun onBackStarted(backEvent: BackEvent) {
                        viewPager.animate().cancel()
                        viewPager.pivotX = viewPager.width * 0.5f
                        viewPager.pivotY = viewPager.height * 0.5f
                    }

                    override fun onBackProgressed(backEvent: BackEvent) {
                        val progress = backEvent.progress.coerceIn(0f, 1f)
                        val scale = 1f - 0.16f * progress
                        val direction = if (backEvent.swipeEdge == BackEvent.EDGE_LEFT) 1f else -1f
                        viewPager.scaleX = scale
                        viewPager.scaleY = scale
                        viewPager.translationX = direction * viewPager.width * 0.08f * progress
                        viewPager.alpha = 1f - 0.45f * progress
                    }

                    override fun onBackCancelled() {
                        viewPager.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .translationX(0f)
                            .alpha(1f)
                            .setDuration(150L)
                            .start()
                    }

                    override fun onBackInvoked() {
                        dismissSafely()
                    }
                }
                backCallback = cb
                dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    cb
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val cb = OnBackInvokedCallback {
                    dismissSafely()
                }
                backCallback = cb
                dialog.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    cb
                )
            }
        }
    }
}