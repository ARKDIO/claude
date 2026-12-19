package com.arkdio.scrolltop

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.roundToInt

/** 기능을 끌 앱을 고르는 화면. 체크한 앱에서는 터치 영역과 버튼이 나오지 않습니다. */
class AppListActivity : Activity() {

    private class AppItem(val pkg: String, val label: String, val icon: Drawable?)

    private val items = ArrayList<AppItem>()
    private val excluded = HashSet<String>()
    private lateinit var adapter: BaseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs.get(this)
        excluded.addAll(prefs.getStringSet(Prefs.EXCLUDED, emptySet()) ?: emptySet())

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.fitsSystemWindows = true
        // 다른 앱이 화면을 가린 상태에서는 터치를 받지 않습니다(터치 가로채기 방지).
        root.filterTouchesWhenObscured = true

        val title = TextView(this)
        title.text = "사용하지 않을 앱"
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        title.setPadding(dp(20), dp(20), dp(20), dp(4))
        root.addView(title)

        val hint = TextView(this)
        hint.text = "체크한 앱에서는 터치 영역과 버튼이 나오지 않아요. (게임, 영상 앱 등)"
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        hint.setPadding(dp(20), 0, dp(20), dp(12))
        root.addView(hint)

        val list = ListView(this)
        adapter = object : BaseAdapter() {
            override fun getCount(): Int = items.size
            override fun getItem(position: Int): Any = items[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = (convertView as? LinearLayout) ?: createRow()
                val item = items[position]
                (row.getChildAt(0) as ImageView).setImageDrawable(item.icon)
                (row.getChildAt(1) as TextView).text = item.label
                (row.getChildAt(2) as CheckBox).isChecked = item.pkg in excluded
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val pkg = items[position].pkg
            if (!excluded.remove(pkg)) excluded.add(pkg)
            prefs.edit().putStringSet(Prefs.EXCLUDED, HashSet(excluded)).apply()
            adapter.notifyDataSetChanged()
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        loadApps()
    }

    private fun createRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(20), dp(10), dp(20), dp(10))

        val icon = ImageView(this)
        row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))

        val label = TextView(this)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        label.setPadding(dp(16), 0, dp(8), 0)
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 행 전체를 눌러 고르도록 체크박스 자체는 터치를 받지 않게 합니다.
        val check = CheckBox(this)
        check.isClickable = false
        check.isFocusable = false
        row.addView(check)
        return row
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val loaded = pm.queryIntentActivities(intent, 0)
                .map { it.activityInfo }
                .filter { it.packageName != packageName }
                .distinctBy { it.packageName }
                .map { AppItem(it.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .sortedWith(compareBy<AppItem> { it.pkg !in excluded }.thenBy { it.label.lowercase() })
            runOnUiThread {
                items.clear()
                items.addAll(loaded)
                adapter.notifyDataSetChanged()
            }
        }.start()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
