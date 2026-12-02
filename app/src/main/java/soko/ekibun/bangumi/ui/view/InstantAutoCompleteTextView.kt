package soko.ekibun.bangumi.ui.view

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatAutoCompleteTextView

/**
 * 允许空输入也保持下拉弹窗展示的 AutoCompleteTextView：
 * 原生 AutoCompleteTextView 在 threshold>=1 且输入框为空时，
 * notifyDataSetChanged() 会触发 PopupDataSetObserver -> updateDropDownForFilter() -> enoughToFilter()==false，
 * 从而在下一帧立刻 dismissDropDown()（表现为下拉框闪一下即消失）。
 */
class InstantAutoCompleteTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.autoCompleteTextViewStyle
) : AppCompatAutoCompleteTextView(context, attrs, defStyleAttr) {

    override fun enoughToFilter(): Boolean = true
}
