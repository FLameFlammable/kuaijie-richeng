package com.kuaijie.richeng

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * 系统分享的接收器：没有界面，把内容转交给 AddActivity 就结束。
 * 文本直接带过去；图片把 base64 带过去。
 */
class ShareActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val intent = intent
        val action = intent.action ?: return finish()
        val type = intent.type ?: ""

        val out = Intent(this, AddActivity::class.java)
        out.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        when {
            action == Intent.ACTION_SEND && type.startsWith("text/") -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                if (text.isNullOrBlank()) return finish()
                out.putExtra(AddActivity.EXTRA_INCOMING_TEXT, text)
            }

            action == Intent.ACTION_SEND && type.startsWith("image/") -> {
                val uri: Uri? = if (android.os.Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                if (uri == null) return finish()

                val b64 = ImageUtil.toBase64Jpeg(this, uri)
                if (b64 == null) {
                    out.putExtra(AddActivity.EXTRA_ERROR, "读不到这张图")
                } else {
                    out.putExtra(AddActivity.EXTRA_INCOMING_IMAGE, b64)
                    out.putExtra(AddActivity.EXTRA_INCOMING_TEXT, "")
                }
            }

            action == Intent.ACTION_SEND_MULTIPLE && type.startsWith("image/") -> {
                val list: List<Uri>? = if (android.os.Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                val first = list?.firstOrNull() ?: return finish()
                val b64 = ImageUtil.toBase64Jpeg(this, first)
                if (b64 != null) out.putExtra(AddActivity.EXTRA_INCOMING_IMAGE, b64)
                if ((list?.size ?: 0) > 1) {
                    out.putExtra(AddActivity.EXTRA_ERROR, "多图暂只处理第一张")
                }
            }

            else -> return finish()
        }

        startActivity(out)
        finish()
    }
}
