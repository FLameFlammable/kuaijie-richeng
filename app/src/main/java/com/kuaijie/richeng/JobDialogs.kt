package com.kuaijie.richeng

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.util.TypedValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/** 作业的「新建 / 编辑」表单，作业页的 + 和详情页的编辑共用一套 */
object JobDialogs {

    fun edit(activity: Activity, job: Job?, onDone: () -> Unit) {
        val dp = { v: Float ->
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics).toInt()
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(8f), dp(24f), 0)
        }
        val titleEt = EditText(activity).apply {
            hint = "作业内容"
            setSingleLine()
            setText(job?.title ?: "")
            setTextColor(activity.getColor(R.color.text_primary))
            setHintTextColor(activity.getColor(R.color.text_secondary))
        }
        val courseEt = EditText(activity).apply {
            hint = "课程（可不填）"
            setSingleLine()
            setText(job?.course ?: "")
            setTextColor(activity.getColor(R.color.text_primary))
            setHintTextColor(activity.getColor(R.color.text_secondary))
        }
        var due = when {
            job != null && job.due > 0L -> job.due
            else -> Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
        val dueBtn = TextView(activity).apply {
            text = "截止：" + Chaoxing.dueText(due)
            textSize = 15f
            setTextColor(activity.getColor(R.color.accent))
            setPadding(0, dp(14f), 0, dp(14f))
            isClickable = true
            setOnClickListener {
                val c = Calendar.getInstance().apply { timeInMillis = due }
                DatePickerDialog(activity, { _, y, m, d ->
                    val nc = Calendar.getInstance()
                    nc.timeInMillis = due
                    nc.set(y, m, d)
                    due = nc.timeInMillis
                    text = "截止：" + Chaoxing.dueText(due)
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }
        }
        box.addView(titleEt)
        box.addView(courseEt)
        box.addView(dueBtn)

        AlertDialog.Builder(activity)
            .setTitle(if (job == null) "加一条作业" else "编辑作业")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val t = titleEt.text.toString().trim()
                if (t.isEmpty()) {
                    Toast.makeText(activity, "作业内容不能空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val course = courseEt.text.toString().trim()
                if (job == null) {
                    JobStore.add(activity, t, course, due)
                } else {
                    JobStore.update(activity, job.copy(title = t, course = course, due = due))
                }
                onDone()
            }
            .show()
    }

    fun confirmDelete(c: Context, job: Job, onDone: () -> Unit) {
        AlertDialog.Builder(c)
            .setTitle("删除作业？")
            .setMessage("「${job.title}」删掉就找不回来了。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                JobStore.remove(c, job.id)
                onDone()
            }
            .show()
    }
}
