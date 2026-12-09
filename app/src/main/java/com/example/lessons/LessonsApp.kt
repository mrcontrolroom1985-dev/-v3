package com.example.lessons

import android.Manifest
import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.widget.*
import org.json.*
import java.text.SimpleDateFormat
import java.util.*

data class Lesson(
    val id: Long, val student: String, val subject: String, val phone: String, val address: String,
    val start: Long, val hasTime: Boolean, val durMin: Int, val r1: Int, val r2: Int, val map: String = ""
)

fun human(m: Int) = when {
    m % 1440 == 0 -> "${m / 1440} يوم"
    m % 60 == 0 -> "${m / 60} ساعة"
    else -> "$m دقيقة"
}

object Store {
    fun toJson(l: List<Lesson>): String {
        val a = JSONArray()
        l.forEach {
            a.put(JSONObject().put("id", it.id).put("s", it.student).put("sub", it.subject)
                .put("p", it.phone).put("a", it.address).put("t", it.start).put("ht", it.hasTime)
                .put("d", it.durMin).put("r1", it.r1).put("r2", it.r2).put("mp", it.map))
        }
        return a.toString(2)
    }

    fun fromJson(s: String): MutableList<Lesson> {
        val a = JSONArray(s)
        return MutableList(a.length()) { i ->
            a.getJSONObject(i).let {
                Lesson(it.getLong("id"), it.getString("s"), it.getString("sub"), it.getString("p"),
                    it.getString("a"), it.getLong("t"), it.optBoolean("ht", true), it.getInt("d"),
                    it.optInt("r1", 1440), it.optInt("r2", it.optInt("m", 60)), it.optString("mp", ""))
            }
        }
    }

    fun load(c: Context): MutableList<Lesson> = try {
        fromJson(c.getSharedPreferences("d", 0).getString("l", "[]") ?: "[]")
    } catch (e: Exception) { mutableListOf() }

    fun save(c: Context, l: List<Lesson>) {
        c.getSharedPreferences("d", 0).edit().putString("l", toJson(l)).apply()
    }
}

class MainActivity : Activity() {
    private lateinit var list: ListView
    private lateinit var chips: LinearLayout
    private lateinit var dateBtn: LinearLayout
    private lateinit var dateTxt: TextView
    private var filter = "الكل"
    private var query = ""
    private var dateFilter: Long? = null
    private var data = listOf<Lesson>()
    private val df = SimpleDateFormat("dd/MM/yyyy - hh:mm a", Locale.ENGLISH)
    private val dfd = SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH)
    private val PRIMARY = Color.parseColor("#1565C0")
    private val DARK = Color.parseColor("#1B2430")
    private val months = arrayOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    private val days = arrayOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

    private class St(val solid: Int, val tint: Int, val dark: Int, val label: String)

    private fun c(h: String) = Color.parseColor(h)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(col: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(col); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun tv(t: String, sp: Float, col: Int = DARK, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(col); if (bold) setTypeface(null, Typeface.BOLD)
    }
    private fun icon(res: Int, col: Int, size: Int) = ImageView(this).apply {
        setImageDrawable(resources.getDrawable(res, theme).mutate().apply { setTint(col) })
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun cal(t: Long) = Calendar.getInstance().apply { timeInMillis = t }
    private fun fmtDate(t: Long) = cal(t).let { "${it[Calendar.DAY_OF_MONTH]}/${it[Calendar.MONTH] + 1}/${it[Calendar.YEAR]}" }
    private fun fmtTime(t: Long) = cal(t).let {
        val h = it[Calendar.HOUR_OF_DAY]
        String.format(Locale.ENGLISH, "%d:%02d %s", if (h % 12 == 0) 12 else h % 12, it[Calendar.MINUTE], if (h < 12) "ص" else "م")
    }
    private fun whenText(l: Lesson) = fmtDate(l.start) + " · " + (if (l.hasTime) fmtTime(l.start) else "بدون وقت")

    private fun dayStart(t: Long) = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun endOf(l: Lesson) =
        if (l.hasTime) l.start + l.durMin * 60000L else dayStart(l.start) + 86400000L - 1

    // أحمر: انتهى | برتقالي: اليوم | أصفر: غداً | أزرق: بعد ذلك
    private fun stat(l: Lesson): St {
        val now = System.currentTimeMillis()
        if (endOf(l) < now) return St(c("#E53935"), c("#FDECEA"), c("#B71C1C"), "انتهى")
        val diff = Math.round((dayStart(l.start) - dayStart(now)) / 86400000.0)
        return when {
            diff <= 0L -> St(c("#FB8C00"), c("#FFF1DD"), c("#8A4B00"), "اليوم")
            diff == 1L -> St(c("#FDD835"), c("#FFF8D6"), c("#6B5700"), "غداً")
            else -> St(c("#1E88E5"), c("#E3F1FE"), c("#0B5FA8"), "قادم")
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms())
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        window.statusBarColor = c("#F4F6FA"); window.navigationBarColor = c("#F4F6FA")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(c("#F4F6FA")); setPadding(dp(16), dp(20), dp(16), 0)
        }

        // الترويسة
        val now = cal(System.currentTimeMillis())
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv("المواعيد", 30f, DARK, true))
            addView(tv("${days[now[Calendar.DAY_OF_WEEK] - 1]} ${now[Calendar.DAY_OF_MONTH]} ${months[now[Calendar.MONTH]]} ${now[Calendar.YEAR]}", 14f, c("#5A6472")))
        }
        val backup = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = shape(Color.WHITE, 14); elevation = dp(2).toFloat()
            addView(icon(R.drawable.ic_dl, PRIMARY, 20)); setOnClickListener { backupMenu() }
        }
        val add = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = shape(PRIMARY, 14); setPadding(dp(16), 0, dp(16), 0)
            addView(icon(R.drawable.ic_plus, Color.WHITE, 18))
            addView(tv("موعد جديد", 15f, Color.WHITE, true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            setOnClickListener { showForm() }
        }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(backup, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(8) })
        head.addView(add, LinearLayout.LayoutParams(-2, dp(44)))
        root.addView(head)

        // البحث بالاسم + زر التاريخ
        val field = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = shape(Color.WHITE, 16)
            elevation = dp(2).toFloat(); setPadding(dp(14), 0, dp(14), 0)
            addView(icon(R.drawable.ic_search, c("#6B7686"), 18))
        }
        val et = EditText(this).apply {
            hint = "ابحث باسم الطالب أو الرقم"; background = null; textSize = 15f; setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s.toString().trim(); refresh() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, x: Int, y: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, x: Int, y: Int) {}
            })
        }
        field.addView(et, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(10) })
        dateTxt = tv("التاريخ", 14f, PRIMARY, true)
        dateBtn = LinearLayout(this).apply {
            gravity = Gravity.CENTER; elevation = dp(2).toFloat(); setPadding(dp(14), 0, dp(14), 0)
            addView(icon(R.drawable.ic_cal, PRIMARY, 18))
            addView(dateTxt, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            setOnClickListener { pickDate() }
        }
        updDateBtn()
        val sRow = LinearLayout(this)
        sRow.addView(field, LinearLayout.LayoutParams(0, dp(48), 1f))
        sRow.addView(dateBtn, LinearLayout.LayoutParams(-2, dp(48)).apply { marginStart = dp(8) })
        root.addView(sRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        // الفلاتر
        chips = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(chips)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14); bottomMargin = dp(4) })

        list = ListView(this).apply {
            divider = null; clipToPadding = false; isVerticalScrollBarEnabled = false
            setPadding(0, dp(4), 0, dp(24)); selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val empty = tv("لا توجد مواعيد", 16f, c("#8A94A3")).apply { gravity = Gravity.CENTER; setPadding(0, dp(48), 0, 0) }
        root.addView(empty, LinearLayout.LayoutParams(-1, -2))
        list.emptyView = empty
        setContentView(root)
        buildChips()
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun pickDate() {
        val k = Calendar.getInstance().apply { dateFilter?.let { timeInMillis = it } }
        val dlg = DatePickerDialog(this, { _, y, m, d ->
            dateFilter = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            updDateBtn(); refresh()
        }, k[Calendar.YEAR], k[Calendar.MONTH], k[Calendar.DAY_OF_MONTH])
        dlg.setButton(DialogInterface.BUTTON_NEUTRAL, "إلغاء الفلتر") { _, _ -> dateFilter = null; updDateBtn(); refresh() }
        dlg.show()
    }

    private fun updDateBtn() {
        val f = dateFilter
        dateTxt.text = if (f == null) "التاريخ" else fmtDate(f).substringBeforeLast("/")
        dateBtn.background = shape(if (f == null) Color.WHITE else c("#DCEBFB"), 16)
    }

    private fun buildChips() {
        chips.removeAllViews()
        listOf("الكل", "اليوم", "غداً", "قادم", "انتهى").forEach { n ->
            val sel = n == filter
            chips.addView(tv(n, 14f, if (sel) Color.WHITE else c("#33404F"), true).apply {
                gravity = Gravity.CENTER; background = shape(if (sel) PRIMARY else Color.WHITE, 20)
                setPadding(dp(18), 0, dp(18), 0); elevation = dp(1).toFloat()
                setOnClickListener { filter = n; buildChips(); refresh() }
            }, LinearLayout.LayoutParams(-2, dp(40)).apply { marginEnd = dp(8) })
        }
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        val (past, up) = Store.load(this).partition { endOf(it) < now }
        data = (up.sortedBy { it.start } + past.sortedByDescending { it.start }).filter { l ->
            (filter == "الكل" || stat(l).label == filter) &&
                (dateFilter == null || dayStart(l.start) == dateFilter) &&
                (query.isEmpty() || l.student.contains(query, true) || l.phone.contains(query))
        }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = data.size
            override fun getItem(p: Int) = data[p]
            override fun getItemId(p: Int) = data[p].id
            override fun getView(p: Int, v: View?, g: ViewGroup?): View {
                val l = data[p]
                val st = stat(l)
                val cl = cal(l.start)
                val tile = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    background = shape(st.tint, 14); clipToOutline = true
                    addView(View(this@MainActivity).apply { setBackgroundColor(st.solid) }, LinearLayout.LayoutParams(-1, dp(16)))
                    addView(tv("${cl[Calendar.DAY_OF_MONTH]}", 26f, st.dark, true).apply { setPadding(0, dp(2), 0, 0) })
                    addView(tv(months[cl[Calendar.MONTH]], 12f, st.dark, true).apply { setPadding(0, 0, 0, dp(6)) })
                }
                val phone = LinearLayout(this@MainActivity).apply {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL
                    background = shape(c("#EEF3FA"), 10); setPadding(dp(9), dp(4), dp(9), dp(4))
                    visibility = if (l.phone.isBlank()) View.GONE else View.VISIBLE
                    addView(icon(R.drawable.ic_phone, c("#1B3A63"), 13))
                    addView(tv(l.phone, 13f, c("#1B3A63"), true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(5) })
                }
                val row1 = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tv(l.student, 18f, DARK, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
                    addView(phone)
                }
                val row2 = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(icon(R.drawable.ic_clock, c("#46505E"), 16))
                    addView(tv(whenText(l), 14f, c("#46505E")), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
                }
                val dot = View(this@MainActivity).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(st.solid) }
                }
                val badge = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL; background = shape(st.tint, 12)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)))
                    addView(tv(st.label, 13f, st.dark, true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
                }
                val row3 = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tv("${l.subject} · ${l.durMin} دقيقة", 13f, c("#5A6472")).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
                    addView(badge)
                }
                val body = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(row1)
                    addView(row2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                    addView(row3, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                }
                val card = LinearLayout(this@MainActivity).apply {
                    background = shape(Color.WHITE, 22); elevation = dp(2).toFloat(); setPadding(dp(14), dp(14), dp(14), dp(14))
                    addView(tile, LinearLayout.LayoutParams(dp(64), -2))
                    addView(body, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
                    setOnClickListener { details(l) }
                }
                return FrameLayout(this@MainActivity).apply {
                    clipChildren = false; clipToPadding = false; setPadding(dp(2), dp(6), dp(2), dp(6)); addView(card)
                }
            }
        }
    }

    private fun details(l: Lesson) {
        val rem = listOf(l.r1, l.r2).filter { it > 0 }.joinToString("، ") { "قبل ${human(it)}" }
        val info = "المادة: ${l.subject}\nالموعد: ${whenText(l)}\nالمدة: ${l.durMin} دقيقة\nالهاتف: ${l.phone}\nالعنوان: ${l.address}" +
            (if (l.hasTime && rem.isNotEmpty()) "\nالتنبيهات: $rem" else "") +
            (if (l.map.isNotBlank()) "\nالموقع: محفوظ على الخريطة" else "")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        box.addView(tv(info, 16f))
        lateinit var dlg: AlertDialog
        fun act(t: String, f: () -> Unit) {
            val danger = t == "حذف"
            box.addView(TextView(this).apply {
                text = t; textSize = 15f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
                setTextColor(if (danger) c("#B71C1C") else PRIMARY)
                background = shape(if (danger) c("#FDECEA") else c("#E8F1FB"), 14)
                setOnClickListener { dlg.dismiss(); f() }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        }
        act("اتصال بولي الأمر") { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${l.phone}"))) }
        act("محادثة واتساب") { openWhatsApp(l.phone) }
        act("الموقع على خرائط جوجل") { openMap(l) }
        act("تعديل") { showForm(l, true) }
        act("نسخ الموعد (للأسبوع القادم)") { showForm(l, false) }
        act("حذف") {
            AlertDialog.Builder(this).setMessage("حذف موعد ${l.student}؟")
                .setPositiveButton("حذف") { _, _ ->
                    Alarms.cancel(this, l)
                    Store.save(this, Store.load(this).filter { it.id != l.id })
                    refresh()
                }.setNegativeButton("إلغاء", null).show()
        }
        dlg = AlertDialog.Builder(this).setTitle(l.student)
            .setView(ScrollView(this).apply { addView(box) }).setNegativeButton("إغلاق", null).create()
        dlg.show()
    }

    // رقم دولي بدون + أو أصفار: الرقم من 8 خانات يعتبر كويتي (965)
    private fun waNumber(p: String): String {
        var d = p.filter { it.isDigit() }
        if (d.startsWith("00")) d = d.substring(2)
        return if (d.length == 8) "965$d" else d
    }

    private fun openWhatsApp(phone: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${waNumber(phone)}")))
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّر فتح واتساب", Toast.LENGTH_LONG).show()
        }
    }

    private fun openMap(l: Lesson) {
        val m = l.map.trim()
        val uri = when {
            m.startsWith("http") -> Uri.parse(m)
            m.isNotEmpty() -> Uri.parse("geo:0,0?q=" + Uri.encode(m))
            l.address.isNotBlank() -> Uri.parse("geo:0,0?q=" + Uri.encode(l.address))
            else -> {
                Toast.makeText(this, "ما في موقع مسجل لهذا الموعد", Toast.LENGTH_LONG).show()
                return
            }
        }
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (e: Exception) { Toast.makeText(this, "تعذّر فتح الخرائط", Toast.LENGTH_LONG).show() }
    }

    private fun conflict(s: Long, e: Long, skipId: Long) = Store.load(this).firstOrNull {
        it.hasTime && it.id != skipId && it.start < e && s < it.start + it.durMin * 60000L
    }

    private fun remRow(label: String, def: Int): Triple<LinearLayout, EditText, Spinner> {
        val n = EditText(this).apply { hint = "بدون"; inputType = 2 }
        val u = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("دقيقة", "ساعة", "يوم"))
        }
        when {
            def <= 0 -> u.setSelection(1)
            def % 1440 == 0 -> { n.setText("${def / 1440}"); u.setSelection(2) }
            def % 60 == 0 -> { n.setText("${def / 60}"); u.setSelection(1) }
            else -> { n.setText("$def"); u.setSelection(0) }
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(tv(label, 14f), LinearLayout.LayoutParams(0, -2, 1.3f))
            addView(n, LinearLayout.LayoutParams(0, -2, 1f))
            addView(u, LinearLayout.LayoutParams(0, -2, 1.2f))
        }
        return Triple(row, n, u)
    }

    private fun mins(n: EditText, u: Spinner) =
        (n.text.toString().toIntOrNull() ?: 0) * intArrayOf(1, 60, 1440)[u.selectedItemPosition]

    // src=null: جديد | edit=true: تعديل | edit=false مع src: نسخ (بعد أسبوع)
    private fun showForm(src: Lesson? = null, edit: Boolean = false) {
        val cal = Calendar.getInstance()
        if (src != null) {
            cal.timeInMillis = src.start; if (!edit) cal.add(Calendar.DAY_OF_YEAR, 7)
        } else cal.add(Calendar.DAY_OF_YEAR, 1)
        fun et(h: String, t: Int = 1, v: String = "") = EditText(this).apply { hint = h; inputType = t; setText(v) }
        val name = et("اسم الطالب", 1, src?.student ?: "")
        val subj = et("المادة", 1, src?.subject ?: "")
        val phone = et("رقم ولي الأمر", 3, src?.phone ?: "")
        val addr = et("العنوان", 1, src?.address ?: "")
        val mapEt = et("رابط الموقع من Google Maps (اختياري)", 1, src?.map ?: "")
        val pasteBtn = Button(this).apply {
            text = "📋 لصق رابط الموقع المنسوخ"
            setOnClickListener {
                val t = getSystemService(ClipboardManager::class.java).primaryClip
                    ?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString() ?: ""
                if (t.isNotBlank()) mapEt.setText(t.trim())
                else Toast.makeText(this@MainActivity, "ما في شي منسوخ", Toast.LENGTH_SHORT).show()
            }
        }
        val mapsBtn = Button(this).apply {
            text = "🗺 افتح خرائط جوجل لاختيار الموقع"
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("geo:0,0?q=" + Uri.encode(addr.text.toString()))))
                } catch (e: Exception) {}
            }
        }
        val dur = et("مدة الحصة بالدقائق", 2, "${src?.durMin ?: 60}")
        val dBtn = Button(this); val tBtn = Button(this)
        val noTime = CheckBox(this).apply {
            text = "بدون تحديد وقت (أحدده لاحقاً)"; isChecked = src != null && !src.hasTime
        }
        val (row1, n1, u1) = remRow("التنبيه الأول قبل:", src?.r1 ?: 1440)
        val (row2, n2, u2) = remRow("التنبيه الثاني قبل:", src?.r2 ?: 60)
        val remBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv("🔔 التنبيهات (اترك الرقم فاضي لإلغاء التنبيه)", 14f, Color.GRAY))
            addView(row1); addView(row2)
        }
        fun upd() {
            dBtn.text = "📅 " + dfd.format(cal.time)
            tBtn.text = "🕒 " + SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(cal.time)
            val v = if (noTime.isChecked) View.GONE else View.VISIBLE
            tBtn.visibility = v; remBox.visibility = v
        }
        upd()
        noTime.setOnCheckedChangeListener { _, _ -> upd() }
        dBtn.setOnClickListener {
            DatePickerDialog(this, { _, y, m, d -> cal.set(y, m, d); upd() },
                cal[Calendar.YEAR], cal[Calendar.MONTH], cal[Calendar.DAY_OF_MONTH]).show()
        }
        tBtn.setOnClickListener {
            TimePickerDialog(this, { _, h, m -> cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, m); upd() },
                cal[Calendar.HOUR_OF_DAY], cal[Calendar.MINUTE], false).show()
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(32, 16, 32, 0)
            listOf(name, subj, phone, addr, mapEt, pasteBtn, mapsBtn, dBtn, noTime, tBtn, dur, remBox).forEach { addView(it) }
        }
        val title = when { src == null -> "موعد جديد"; edit -> "تعديل الموعد"; else -> "نسخ موعد (بعد أسبوع)" }
        val dlg = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(form) })
            .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (name.text.isBlank() || subj.text.isBlank()) {
                Toast.makeText(this, "اكتب اسم الطالب والمادة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val hasTime = !noTime.isChecked
            if (!hasTime) { cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0) }
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            val d = dur.text.toString().toIntOrNull() ?: 60
            val s = cal.timeInMillis
            if (hasTime) {
                val c = conflict(s, s + d * 60000L, if (edit) src!!.id else -1L)
                if (c != null) {
                    val tf = SimpleDateFormat("hh:mm a", Locale.ENGLISH)
                    AlertDialog.Builder(this).setTitle("⚠️ تداخل في توقيت الدروس")
                        .setMessage("في درس بنفس الوقت أو خلاله:\n\n👤 ${c.student} - ${c.subject}\n🕒 ${df.format(Date(c.start))}\nينتهي ${tf.format(Date(c.start + c.durMin * 60000L))}\n\nغيّر وقت الدرس.")
                        .setPositiveButton("حسناً", null).show()
                    return@setOnClickListener
                }
            }
            val l = Lesson(if (edit) src!!.id else System.currentTimeMillis(), name.text.toString(),
                subj.text.toString(), phone.text.toString(), addr.text.toString(), s, hasTime, d,
                mins(n1, u1), mins(n2, u2), mapEt.text.toString().trim())
            if (edit) Alarms.cancel(this, src!!)
            val all = Store.load(this)
            val idx = all.indexOfFirst { it.id == l.id }
            if (idx >= 0) all[idx] = l else all.add(l)
            Store.save(this, all)
            Alarms.set(this, l)
            dlg.dismiss()
            refresh()
        }
    }

    // ---------- النسخ الاحتياطي ----------
    private fun backupMenu() {
        AlertDialog.Builder(this).setTitle("النسخ الاحتياطي").setItems(arrayOf(
            "💾 حفظ نسخة في ملف", "📨 مشاركة النسخة (واتساب / تيليجرام ...)",
            "📂 استرجاع من ملف", "📋 استرجاع من نص منسوخ"
        )) { _, i ->
            when (i) {
                0 -> startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "lessons-backup-" +
                        SimpleDateFormat("yyyyMMdd", Locale.ENGLISH).format(Date()) + ".json"), 11)
                1 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, Store.toJson(Store.load(this))), "مشاركة النسخة"))
                2 -> startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 12)
                3 -> {
                    val cm = getSystemService(ClipboardManager::class.java)
                    importJson(cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: "")
                }
            }
        }.show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (res != RESULT_OK || uri == null) return
        try {
            if (req == 11) {
                contentResolver.openOutputStream(uri)?.use { it.write(Store.toJson(Store.load(this)).toByteArray()) }
                Toast.makeText(this, "تم حفظ النسخة ✅", Toast.LENGTH_LONG).show()
            } else if (req == 12) {
                importJson(contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: "")
            }
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّرت العملية", Toast.LENGTH_LONG).show()
        }
    }

    // يضيف المواعيد غير الموجودة فقط (لا يحذف ولا يكرر)
    private fun importJson(text: String) {
        try {
            val cur = Store.load(this)
            val ids = cur.map { it.id }.toSet()
            val add = Store.fromJson(text.trim()).filter { it.id !in ids }
            cur.addAll(add)
            Store.save(this, cur)
            add.forEach { Alarms.set(this, it) }
            refresh()
            Toast.makeText(this, "تم استرجاع ${add.size} موعد ✅", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "النص أو الملف غير صالح", Toast.LENGTH_LONG).show()
        }
    }
}

object Alarms {
    private fun code(l: Lesson, k: Int) = (l.id % 1000000).toInt() * 2 + k

    private fun pi(c: Context, l: Lesson, k: Int, title: String = "", text: String = ""): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java)
            .putExtra("title", title).putExtra("text", text).putExtra("n", code(l, k))
        return PendingIntent.getBroadcast(c, code(l, k), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun set(c: Context, l: Lesson) {
        if (!l.hasTime) return
        val am = c.getSystemService(AlarmManager::class.java)
        val time = SimpleDateFormat("hh:mm a", Locale("ar")).format(Date(l.start))
        val body = "${l.subject} - ${l.student} الساعة $time"
        listOf(l.r1, l.r2).forEachIndexed { k, m ->
            if (m <= 0) return@forEachIndexed
            val t = l.start - m * 60000L
            if (t <= System.currentTimeMillis()) return@forEachIndexed
            val p = pi(c, l, k, "تذكير: درس بعد ${human(m)}", body)
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, p)
        }
    }

    fun cancel(c: Context, l: Lesson) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(pi(c, l, 0)); am.cancel(pi(c, l, 1))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(NotificationChannel("lessons", "مواعيد الدروس", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "lessons")
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(i.getStringExtra("title")).setContentText(i.getStringExtra("text"))
            .setContentIntent(open).setAutoCancel(true).build()
        nm.notify(i.getIntExtra("n", 0), n)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Store.load(c).forEach { Alarms.set(c, it) }
    }
}
