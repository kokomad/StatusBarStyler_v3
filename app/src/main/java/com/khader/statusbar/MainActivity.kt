package com.khader.statusbar

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var col: LinearLayout
    private lateinit var status: TextView
    private lateinit var logTv: TextView
    private lateinit var grant: Button
    private val switches = LinkedHashMap<String, Switch>()
    private var blacklist = LinkedHashSet<String>()
    private var loading = false

    private val binderL = Shizuku.OnBinderReceivedListener { runOnUiThread { upd() } }
    private val deadL = Shizuku.OnBinderDeadListener { runOnUiThread { upd() } }
    private val permL = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread {
            upd()
            loadBlacklist()
        }
    }

    private val slots = listOf(
        "alarm_clock" to "المنبه",
        "vpn" to "VPN",
        "bluetooth" to "البلوتوث",
        "wifi" to "الواي فاي",
        "mobile" to "شبكة الجوال",
        "volume" to "الصوت",
        "location" to "الموقع",
        "hotspot" to "النقطة الساخنة",
        "nfc" to "NFC",
        "zen" to "عدم الإزعاج",
        "rotate" to "تدوير الشاشة",
        "headset" to "السماعة",
        "battery" to "البطارية",
        "clock" to "الساعة"
    )

    private val d: Float get() = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0B1220.toInt()

        val root = ScrollView(this)
        root.setBackgroundColor(0xFF0B1220.toInt())
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(16), dp(16), dp(32))
        root.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        col.addView(tv("شريط حالتي", 26f, Color.WHITE, true))
        col.addView(tv("تلوين شريط الحالة الأصلي عبر Shizuku", 14f, 0xFF8FA3C0.toInt()))

        status = tv("", 15f, 0xFFFFD54F.toInt(), true)
        col.addView(status)
        grant = Button(this)
        grant.text = "منح صلاحية Shizuku"
        grant.setOnClickListener {
            try {
                Shizuku.requestPermission(100)
            } catch (e: Throwable) {
                toast("تعذّر طلب الصلاحية: ${e.message}")
            }
        }
        col.addView(grant)

        // Colors
        col.addView(section("لون أيقونات الشريط (الساعة والبطارية والشبكة)"))
        val lines = try {
            assets.open("overlays/colors.txt").bufferedReader().readLines().filter { it.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
        if (lines.isEmpty()) {
            col.addView(tv("لم تُبنَ ملفات الألوان. شغّل الـ workflow كاملاً.", 13f, 0xFFFF8A80.toInt()))
        }
        lines.chunked(4).forEach { rowItems ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            rowItems.forEach { line ->
                val parts = line.trim().split(" ", limit = 2)
                val hex = parts[0]
                val name = if (parts.size > 1) parts[1] else hex
                row.addView(swatch(hex, name))
            }
            col.addView(row)
        }

        col.addView(tv("لون مخصص (بدون ملف APK)", 14f, 0xFFB8C4D9.toInt()))
        var hue = 200
        var bri = 100
        fun cc(): Int = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.9f, bri / 100f))
        val prev = View(this)
        prev.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30))
        prev.setBackgroundColor(cc())
        col.addView(seek(360, 200) { hue = it; prev.setBackgroundColor(cc()) })
        col.addView(seek(100, 100) { bri = maxOf(it, 10); prev.setBackgroundColor(cc()) })
        col.addView(prev)
        val ap = Button(this)
        ap.text = "تطبيق اللون المخصص"
        ap.setOnClickListener {
            if (!need()) return@setOnClickListener
            val c = cc()
            bg { log(fab(c)) }
        }
        col.addView(ap)

        val reset = Button(this)
        reset.text = "إعادة اللون الأصلي"
        reset.setOnClickListener { resetColors() }
        col.addView(reset)

        val restart = Button(this)
        restart.text = "إعادة تشغيل واجهة النظام (إن لم يتغير اللون)"
        restart.setOnClickListener { restartUi() }
        col.addView(restart)

        // Hide icons
        col.addView(section("إخفاء أيقونات من الشريط الأصلي"))
        slots.forEach { (slot, label) ->
            val s = Switch(this)
            s.text = label
            s.setTextColor(Color.WHITE)
            s.textSize = 15f
            s.setPadding(0, dp(8), 0, dp(8))
            s.setOnCheckedChangeListener { _, b ->
                if (loading) return@setOnCheckedChangeListener
                if (b) blacklist.add(slot) else blacklist.remove(slot)
                applyBlacklist()
            }
            switches[slot] = s
            col.addView(s)
        }

        col.addView(section("نتيجة آخر أمر"))
        logTv = tv("-", 12f, 0xFF8FA3C0.toInt())
        logTv.setTextIsSelectable(true)
        col.addView(logTv)

        col.addView(
            tv(
                "ملاحظة: التلوين يستخدم Overlay موارد (RRO) على واجهة النظام. نجاحه يعتمد على سماح واجهة هاتفك بذلك، " +
                    "ويغيّر لون كل أيقونات الشريط معاً، ولا يمكن تلوين كل أيقونة بلون مختلف.",
                12f, 0xFF8FA3C0.toInt()
            )
        )
        col.addView(tv("تطوير: خضر أبو صالحه\nmankhader@gmail.com", 13f, 0xFF00E5FF.toInt(), true))

        Shizuku.addBinderReceivedListenerSticky(binderL)
        Shizuku.addBinderDeadListener(deadL)
        Shizuku.addRequestPermissionResultListener(permL)
        upd()
        loadBlacklist()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderL)
        Shizuku.removeBinderDeadListener(deadL)
        Shizuku.removeRequestPermissionResultListener(permL)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        upd()
    }

    // ---------- helpers ----------

    private fun ping(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    private fun ready(): Boolean = ping() && try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    private fun upd() {
        val p = ping()
        val ok = ready()
        status.text = when {
            !p -> "Shizuku غير مشغّل — افتح تطبيق Shizuku وشغّله ثم ارجع"
            !ok -> "Shizuku يعمل — يلزم منح الصلاحية"
            else -> "Shizuku جاهز ✓"
        }
        grant.visibility = if (p && !ok) View.VISIBLE else View.GONE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun log(s: String) = runOnUiThread { logTv.text = s }

    private fun bg(block: () -> Unit) {
        Thread { block() }.start()
    }

    private fun need(): Boolean {
        if (!ready()) {
            toast("شغّل Shizuku وامنح الصلاحية أولاً")
            return false
        }
        return true
    }

    private val uninstallAll =
        "pm list packages com.khader.sbtint | cut -d: -f2 | while read p; do pm uninstall \$p; done"

    private val fabRes = listOf(
        "light_mode_icon_color_single_tone" to false,
        "dark_mode_icon_color_single_tone" to false,
        "light_mode_icon_color_dual_tone_fill" to false,
        "dark_mode_icon_color_dual_tone_fill" to false,
        "light_mode_icon_color_dual_tone_background" to true,
        "dark_mode_icon_color_dual_tone_background" to true
    )

    private fun fab(color: Int): String {
        val sb = StringBuilder()
        fabRes.forEachIndexed { i, pair ->
            val a = if (pair.second) 0x55 else 0xFF
            val c = (a shl 24) or (color and 0xFFFFFF)
            val rn = "com.android.systemui:color/${pair.first}"
            val base = "cmd overlay fabricate --target com.android.systemui --name sbtint$i $rn"
            var r = Sh.run("$base color $c")
            if (r.first != 0 || r.second.contains("rror")) r = Sh.run("$base 28 $c")
            val e = Sh.run("cmd overlay enable --user 0 com.android.shell:sbtint$i")
            sb.append("fab$i: ${r.second.take(110)} | ${e.second.take(110)}\n")
        }
        return sb.toString()
    }

    private fun seek(max: Int, init: Int, on: (Int) -> Unit): SeekBar {
        val s = SeekBar(this)
        s.max = max
        s.progress = init
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                on(p)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        return s
    }

    private fun applyColor(hex: String) {
        if (!need()) return
        bg {
            try {
                val f = fab(Color.parseColor("#$hex"))
                val bytes = assets.open("overlays/$hex.apk").readBytes()
                val pkg = "com.khader.sbtint.c$hex"
                val r1 = Sh.run(uninstallAll)
                val r2 = Sh.run("pm install -r -S ${bytes.size}", bytes)
                val r3 = Sh.run("cmd overlay enable --user 0 $pkg; cmd overlay list | grep sbtint")
                log(f + "install(${r2.first}): ${r2.second}\nenable: ${r3.second}")
            } catch (e: Exception) {
                log("خطأ: ${e.message}")
            }
        }
    }

    private fun resetColors() {
        if (!need()) return
        bg {
            val r = Sh.run(uninstallAll)
            for (i in 0..5) Sh.run("cmd overlay disable --user 0 com.android.shell:sbtint$i")
            log("reset(${r.first}): ${r.second}")
        }
    }

    private fun restartUi() {
        if (!need()) return
        bg {
            val r = Sh.run("killall com.android.systemui 2>/dev/null || am crash com.android.systemui")
            log("restart(${r.first}): ${r.second}")
        }
    }

    private fun loadBlacklist() {
        if (!ready()) return
        bg {
            val r = Sh.run("settings get secure icon_blacklist")
            val set = LinkedHashSet<String>()
            if (r.second.isNotBlank() && r.second != "null") {
                r.second.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { set.add(it) }
            }
            runOnUiThread {
                blacklist = set
                loading = true
                switches.forEach { (k, s) -> s.isChecked = k in blacklist }
                loading = false
            }
        }
    }

    private fun applyBlacklist() {
        if (!need()) return
        val csv = blacklist.joinToString(",")
        bg {
            val r = if (csv.isEmpty()) {
                Sh.run("settings delete secure icon_blacklist")
            } else {
                Sh.run("settings put secure icon_blacklist $csv")
            }
            log("icons(${r.first}): ${r.second}")
        }
    }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        if (bold) v.typeface = Typeface.DEFAULT_BOLD
        v.setPadding(0, dp(8), 0, dp(4))
        return v
    }

    private fun section(t: String): TextView {
        val v = tv(t, 17f, 0xFF00E5FF.toInt(), true)
        v.setPadding(0, dp(22), 0, dp(6))
        return v
    }

    private fun swatch(hex: String, name: String): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val c = View(this)
        val lp = LinearLayout.LayoutParams(dp(46), dp(46))
        lp.setMargins(0, dp(6), 0, dp(2))
        c.layoutParams = lp
        c.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#$hex"))
            setStroke(dp(2), 0x88FFFFFF.toInt())
        }
        box.addView(c)
        val t = TextView(this)
        t.text = name
        t.textSize = 11f
        t.setTextColor(0xFFB8C4D9.toInt())
        t.gravity = Gravity.CENTER
        box.addView(t)
        box.setOnClickListener { applyColor(hex) }
        return box
    }
}
