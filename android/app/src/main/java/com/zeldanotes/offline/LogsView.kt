package com.zeldanotes.offline

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogsView(private val activity: MainActivity) : LinearLayout(activity) {
    private val adapter = LogAdapter()
    private val listView: ListView
    private val tvCount: TextView
    private val chips = LinkedHashMap<String, TextView>()
    private var filter = "all"
    private var autoScroll = true
    private var items: List<LogItem> = emptyList()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    init {
        orientation = VERTICAL
        setBackgroundColor(Pal.CREAM_BG)

        val head = LinearLayout(activity).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.setPadding(activity.dpI(18f), activity.dpI(16f), activity.dpI(18f), activity.dpI(4f))
        val col = LinearLayout(activity).apply { orientation = VERTICAL }
        col.addView(activity.textView(I18n.s("Service log", "服务日志"), 21f, Pal.INK, serif = true, bold = true))
        tvCount = activity.textView(I18n.s("0 entries", "共 0 条"), 11.5f, Pal.INK_SOFT)
        col.addView(tvCount, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dpI(3f) })
        head.addView(col, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val copy = activity.textView(I18n.s("Copy", "复制"), 12f, Pal.FOREST, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rRect(Pal.CARD, 18f, Pal.LINE, 1f))
            setPadding(activity.dpI(14f), activity.dpI(7f), activity.dpI(14f), activity.dpI(7f))
            setOnClickListener { copyAll() }
        }
        head.addView(copy)
        val clear = activity.textView(I18n.s("Clear", "清空"), 12f, Pal.INK_SOFT, medium = true, gravity = Gravity.CENTER).apply {
            background = activity.ripple(activity.rRect(Pal.CARD, 18f, Pal.LINE, 1f))
            setPadding(activity.dpI(14f), activity.dpI(7f), activity.dpI(14f), activity.dpI(7f))
            setOnClickListener {
                Bus.clearLogs()
                activity.toast(I18n.s("UI log cleared (database events are unchanged)", "已清空界面日志（数据库事件不受影响）"))
                refresh()
            }
        }
        head.addView(clear, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = activity.dpI(8f) })
        addView(head, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val filterRow = LinearLayout(activity).apply { orientation = HORIZONTAL }
        filterRow.setPadding(activity.dpI(18f), activity.dpI(10f), activity.dpI(18f), activity.dpI(10f))
        for ((key, label) in listOf(
            "all" to I18n.s("All", "全部"),
            "switch" to "Switch",
            "system" to I18n.s("System", "系统"),
            "error" to I18n.s("Errors", "错误")
        )) {
            val chip = activity.textView(label, 12f, Pal.INK_SOFT, medium = true, gravity = Gravity.CENTER)
            chip.setPadding(activity.dpI(14f), activity.dpI(6f), activity.dpI(14f), activity.dpI(6f))
            chip.setOnClickListener { filter = key; renderChips(); refresh() }
            filterRow.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = activity.dpI(8f) })
            chips[key] = chip
        }
        addView(filterRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val tip = activity.textView(
            I18n.s("Live Root, network, DNS and Switch events; the latest 800 entries are kept.", "实时显示 Root、网络、DNS 与 Switch 连接事件；最多保留 800 条。"),
            11.5f, Pal.INK_FAINT
        )
        tip.setPadding(activity.dpI(18f), 0, activity.dpI(18f), activity.dpI(8f))
        addView(tip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        listView = ListView(activity).apply {
            divider = null
            dividerHeight = 0
            clipToPadding = false
            setPadding(0, activity.dpI(2f), 0, activity.dpI(12f))
            setBackgroundColor(Pal.CREAM_BG)
            adapter = this@LogsView.adapter
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
                override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                    autoScroll = totalItemCount == 0 || firstVisibleItem + visibleItemCount >= totalItemCount - 1
                }
            })
        }
        addView(listView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        renderChips()
        refresh()
    }

    private fun renderChips() {
        for ((key, chip) in chips) {
            if (key == filter) {
                chip.setTextColor(Pal.CREAM_TEXT)
                chip.background = activity.rRect(Pal.FOREST, 18f)
            } else {
                chip.setTextColor(Pal.INK_SOFT)
                chip.background = activity.rRect(Pal.CARD, 18f, Pal.LINE, 1f)
            }
            chip.setPadding(activity.dpI(14f), activity.dpI(6f), activity.dpI(14f), activity.dpI(6f))
        }
    }

    fun refresh() {
        val all = Bus.logs
        items = when (filter) {
            "all" -> all
            else -> all.filter { Bus.logCategory(it.kind) == filter }
        }
        tvCount.text = countText(all.size) + if (filter == "all") "" else I18n.s(" · ${items.size} shown", " · 当前筛选 ${items.size} 条")
        adapter.notifyDataSetChanged()
        if (items.isNotEmpty() && autoScroll) {
            listView.post { listView.setSelection(items.size - 1) }
        }
    }

    private fun copyAll() {
        if (items.isEmpty()) {
            activity.toast(I18n.s("No logs to copy", "没有可复制的日志"))
            return
        }
        val sb = StringBuilder()
        for (l in items) {
            sb.append(timeFmt.format(Date(l.time))).append("  [").append(Bus.kindLabel(l.kind)).append("]  ").append(l.text).append('\n')
        }
        activity.copyText(sb.toString().trimEnd(), I18n.s("Copied ${items.size} log entries", "已复制 ${items.size} 条日志"))
    }

    private fun countText(n: Int): String =
        I18n.s(if (n == 1) "1 entry" else "$n entries", "共 $n 条")

    private inner class LogAdapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val root: LinearLayout
            val holder: Holder
            if (convertView is LinearLayout && convertView.tag is Holder) {
                root = convertView
                holder = convertView.tag as Holder
            } else {
                root = LinearLayout(activity).apply {
                    orientation = VERTICAL
                    setPadding(activity.dpI(16f), activity.dpI(6f), activity.dpI(16f), activity.dpI(6f))
                    layoutParams = AbsListView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                }
                val card = LinearLayout(activity).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.TOP
                    setPadding(activity.dpI(12f), activity.dpI(10f), activity.dpI(12f), activity.dpI(10f))
                    background = activity.rRect(Pal.CARD, 16f, Pal.LINE, 1f)
                }
                val time = activity.textView("", 10.5f, Pal.INK_FAINT)
                time.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
                card.addView(time, LayoutParams(activity.dpI(58f), LayoutParams.WRAP_CONTENT))
                val badge = activity.textView("", 10f, Pal.FOREST, medium = true, gravity = Gravity.CENTER)
                card.addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                val msg = activity.textView("", 12.5f, Pal.INK)
                msg.maxLines = 5
                card.addView(msg, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = activity.dpI(9f) })
                root.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                holder = Holder(time, badge, msg, card)
                root.tag = holder
            }
            val l = items[position]
            holder.time.text = timeFmt.format(Date(l.time))
            holder.badge.text = Bus.kindLabel(l.kind)
            val cat = Bus.logCategory(l.kind)
            val fg = when (cat) { "error" -> Pal.DANGER; "system" -> Pal.INK_SOFT; else -> Pal.FOREST }
            val bg = when (cat) { "error" -> Pal.DANGER_BG; "system" -> Pal.PARCHMENT; else -> Pal.SUCCESS_BG }
            holder.badge.setTextColor(fg)
            holder.badge.background = activity.rRect(bg, 8f)
            holder.badge.setPadding(activity.dpI(7f), activity.dpI(3f), activity.dpI(7f), activity.dpI(3f))
            holder.msg.text = l.text
            holder.msg.setTextColor(if (cat == "error") Pal.DANGER else Pal.INK)
            holder.card.background = activity.rRect(Pal.CARD, 16f, Pal.LINE, 1f)
            return root
        }
    }

    private data class Holder(val time: TextView, val badge: TextView, val msg: TextView, val card: LinearLayout)
}
