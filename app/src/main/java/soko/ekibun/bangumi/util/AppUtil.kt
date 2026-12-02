package soko.ekibun.bangumi.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.bumptech.glide.load.resource.gif.GifDrawable
import soko.ekibun.bangumi.App
import soko.ekibun.bangumi.BuildConfig
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.api.github.Github
import soko.ekibun.bangumi.api.github.bean.Release
import soko.ekibun.bangumi.ui.view.BaseActivity
import soko.ekibun.bangumi.ui.web.WebActivity
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * App工具库
 */
object AppUtil {

    private fun saveDrawableToPath(drawable: Drawable, path: String) {
        try {
            File(path).parentFile?.mkdirs()
            val stream = FileOutputStream(path, false) // overwrites this image every time
            if (drawable is GifDrawable) {
                val newGifDrawable = (drawable.constantState!!.newDrawable().mutate()) as GifDrawable
                val byteBuffer = newGifDrawable.buffer
                val bytes = ByteArray(byteBuffer.capacity())
                (byteBuffer.duplicate().clear() as ByteBuffer).get(bytes)
                stream.write(bytes, 0, bytes.size)
            } else if (drawable is BitmapDrawable) {
                drawable.bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            stream.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun deleteAllFiles(root: File) {
        val files = root.listFiles()
        if (files != null) for (f in files) {
            if (f.isDirectory) { // 判断是否为文件夹
                deleteAllFiles(f)
                try {
                    f.delete()
                } catch (e: java.lang.Exception) {
                }
            } else {
                if (f.exists()) { // 判断是否存在
                    deleteAllFiles(f)
                    try {
                        f.delete()
                    } catch (e: java.lang.Exception) {
                    }
                }
            }
        }
    }

    /**
     * 分享字符串
     * @param context Context
     * @param str String
     */
    fun shareString(context: Context, str: String?){
        val intent = Intent(Intent.ACTION_SEND)
        intent.putExtra(Intent.EXTRA_TEXT, str)
        intent.type = "text/plain"
        context.startActivity(Intent.createChooser(intent, context.resources.getString(R.string.share)))
    }

    /**
     * 分享图片
     */
    fun shareDrawable(context: Context, drawable: Drawable) {
        try {
            val cachePath = File(context.cacheDir, "images")
            cachePath.mkdirs() // don't forget to make the directory
            deleteAllFiles(cachePath)
            val fileName = "image_${System.currentTimeMillis()}"
            saveDrawableToPath(drawable, "$cachePath/$fileName")
            val imageFile = File(cachePath, fileName)
            val contentUri = FileProvider.getUriForFile(context, "soko.ekibun.bangumi.fileprovider", imageFile)

            if (contentUri != null) {
                val shareIntent = Intent()
                shareIntent.action = Intent.ACTION_SEND
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) // temp permission for receiving app to read this file
                shareIntent.setDataAndType(contentUri, "image/*")
                shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri)
                context.startActivity(Intent.createChooser(shareIntent, "分享图片"))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * 打开浏览器
     * @param context Context
     * @param url String
     */
    fun openBrowser(context: Context, url: String?){
        try{
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }catch(e: Exception){ e.printStackTrace() }
    }

    internal fun isNewerRelease(
        tag: String?,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        if (tag.isNullOrBlank()) return false
        val version = tag.split("-")
        val versionName = version.getOrNull(0) ?: ""
        val versionCode = version.getOrNull(1)?.toIntOrNull()
        return when {
            versionCode != null && versionCode > 0 ->
                versionCode > currentVersionCode ||
                    (versionCode == currentVersionCode && versionName > currentVersionName)
            else -> versionName > currentVersionName
        }
    }

    internal fun shouldPromptUpdate(
        tag: String?,
        checkIgnore: Boolean,
        ignoredTag: String?,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean {
        return isNewerRelease(tag, currentVersionName, currentVersionCode) &&
            (!checkIgnore || ignoredTag != tag)
    }

    internal fun resolveReleaseDownloadUrl(release: Release): String? {
        return release.assets
            ?.firstOrNull {
                it.name?.endsWith(".apk", ignoreCase = true) == true &&
                    !it.browser_download_url.isNullOrBlank()
            }
            ?.browser_download_url
            ?: release.assets?.firstOrNull { !it.browser_download_url.isNullOrBlank() }?.browser_download_url
            ?: release.html_url?.takeIf { it.isNotBlank() }
    }

    /**
     * 检测更新
     * @param activity Activity
     * @param checkIgnore Boolean
     * @param onLatest Function0<Unit>
     */
    fun checkUpdate(activity: BaseActivity, checkIgnore: Boolean = true, onLatest: () -> Unit = {}) {
        when (BuildConfig.FLAVOR) {
            "github" -> {
                activity.subscribe {
                    val releases = Github.releases().filter { it.draft != true && it.prerelease != true }
                    val release = releases.firstOrNull() ?: run {
                        onLatest()
                        return@subscribe
                    }
                    if (shouldPromptUpdate(
                            tag = release.tag_name,
                            checkIgnore = checkIgnore,
                            ignoredTag = App.app.sp.getString("ignore_tag", "")
                        )
                    ) {
                        val changelog = releases
                            .filter { isNewerRelease(it.tag_name) }
                            .joinToString("\n\n") { "${it.tag_name}\n${it.body.orEmpty()}" }
                        AlertDialog.Builder(activity)
                            .setTitle(activity.getString(R.string.parse_new_version, release.tag_name))
                            .setMessage(changelog)
                            .setPositiveButton(R.string.update_now) { _, _ ->
                                AppUpdateManager.startUpdate(activity, release)
                            }
                            .setNeutralButton(R.string.update_browser_download) { _, _ ->
                                resolveReleaseDownloadUrl(release)?.let { url ->
                                    WebActivity.launchUrl(activity, url, "")
                                }
                            }
                            .setNegativeButton(R.string.ignore) { _, _ ->
                                App.app.sp.edit().putString("ignore_tag", release.tag_name).apply()
                            }.show()
                    } else {
                        onLatest()
                    }
                }
            }
            "coolapk" -> {
                WebActivity.launchUrl(activity, "https://www.coolapk.com/apk/soko.ekibun.bangumi", "")
            }
        }
    }
}