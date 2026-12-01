package soko.ekibun.bangumi.ui.view

import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.LayoutRes
import androidx.fragment.app.DialogFragment
import kotlinx.android.synthetic.main.base_dialog.view.*
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.model.ThemeModel

/**
 * 基础对话框
 * @property resId Int
 * @property contentView View?
 * @property title String
 * @constructor
 */
abstract class BaseDialog(@LayoutRes private val resId: Int) :
    DialogFragment() {
    var contentView: View? = null
    abstract val title: String
    abstract fun onViewCreated(view: View)

    private var backCallback: Any? = null
    private var isBackCallbackRegistered = false

    protected open fun canHandleBackInternal(): Boolean = false
    protected open fun handleBackInternal(): Boolean = false
    protected open fun onInternalBackProgressed(progress: Float) {}
    protected open fun onInternalBackCancelled() {}

    private fun getBackAnimSheetView(): View? {
        val root = contentView ?: return null
        return root.findViewById(R.id.bottom_sheet)
            ?: root.findViewById(R.id.item_content)
            ?: (root as? ViewGroup)?.let { vg ->
                if (vg.childCount > 1) vg.getChildAt(1) else root
            }
            ?: root
    }

    @SuppressLint("InflateParams")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        super.onCreate(savedInstanceState)
        val view = contentView ?: inflater.inflate(resId, null)
        contentView = view

        view.item_outside?.setOnClickListener {
            if (!(it.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(view.windowToken, 0)
            ) dismiss()
        }
        view.btn_dismiss?.setOnClickListener {
            dismiss()
        }
        view.dialog_title?.text = title

        onViewCreated(view)

        dialog?.window?.let { ThemeModel.updateNavigationTheme(it, it.context) }

        dialog?.window?.attributes?.let {
            it.dimAmount = 0.6f
            dialog?.window?.attributes = it
        }
        dialog?.window?.setWindowAnimations(R.style.AnimDialog)
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return view
    }

    override fun onStart() {
        super.onStart()
        registerDialogBackCallback()
    }

    override fun onStop() {
        unregisterDialogBackCallback()
        super.onStop()
    }

    override fun onDismiss(dialog: DialogInterface) {
        unregisterDialogBackCallback()
        super.onDismiss(dialog)
    }

    private fun registerDialogBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isBackCallbackRegistered) return
        val dispatcher = dialog?.onBackInvokedDispatcher ?: return
        val callback: OnBackInvokedCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            object : OnBackAnimationCallback {
                private var handlingInternal = false

                override fun onBackStarted(backEvent: BackEvent) {
                    handlingInternal = canHandleBackInternal()
                    if (!handlingInternal) {
                        getBackAnimSheetView()?.animate()?.cancel()
                    }
                }

                override fun onBackProgressed(backEvent: BackEvent) {
                    val progress = backEvent.progress.coerceIn(0f, 1f)
                    if (handlingInternal) {
                        onInternalBackProgressed(progress)
                        return
                    }
                    val sheet = getBackAnimSheetView() ?: return
                    val rootHeight = (contentView?.height ?: 0).coerceAtLeast(1).toFloat()
                    val sheetHeight = sheet.height.toFloat().coerceAtLeast(200f)
                    val maxOffset = minOf(sheetHeight * 0.35f, rootHeight * 0.35f)
                    sheet.translationY = maxOffset * progress
                    dialog?.window?.setDimAmount(0.6f * (1f - 0.5f * progress))
                }

                override fun onBackCancelled() {
                    if (handlingInternal) {
                        onInternalBackCancelled()
                    } else {
                        getBackAnimSheetView()?.animate()?.translationY(0f)?.setDuration(150L)?.start()
                        dialog?.window?.setDimAmount(0.6f)
                    }
                    handlingInternal = false
                }

                override fun onBackInvoked() {
                    handlingInternal = false
                    if (!handleBackInternal()) {
                        dismissAllowingStateLoss()
                    }
                }
            }
        } else {
            OnBackInvokedCallback {
                if (!handleBackInternal()) {
                    dismissAllowingStateLoss()
                }
            }
        }
        backCallback = callback
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        isBackCallbackRegistered = true
    }

    private fun unregisterDialogBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isBackCallbackRegistered) return
        (backCallback as? OnBackInvokedCallback)?.let { cb ->
            try {
                dialog?.onBackInvokedDispatcher?.unregisterOnBackInvokedCallback(cb)
            } catch (_: Exception) {
            }
        }
        isBackCallbackRegistered = false
        backCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.AppTheme_Dialog)
    }
}