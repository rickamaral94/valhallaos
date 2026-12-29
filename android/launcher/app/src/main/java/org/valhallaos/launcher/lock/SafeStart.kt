package org.valhallaos.launcher.lock

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import org.valhallaos.launcher.MainActivity
import org.valhallaos.launcher.ui.isConsole
import kotlin.system.exitProcess

/**
 * A launcher that keeps closing itself would leave the console without a home.
 * After [LIMIT] falls in a row, home is a plain page ([SafeActivity]) with
 * Android's bars and buttons back. From it the person tries again or hands home
 * to LineageOS's own (Launcher3), where an icon leads back here. A new version
 * tries by itself. Only on Valhalla OS; elsewhere there is another home to pick.
 */
object SafeStart {
    private const val LIMIT = 3
    private const val WINDOW_MS = 3 * 60_000L

    /** Decided before anything else of the launcher runs. */
    var on = false
        private set

    // Readable before the first PIN, like everything that runs at that point.
    private fun prefs(context: Context) = context.createDeviceProtectedStorageContext().getSharedPreferences("safe", Context.MODE_PRIVATE)

    // Not the file's date: on the system image it does not follow the launcher.
    private fun version(context: Context) =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    /** Never throws: a mistake here would be the very thing it is for. */
    fun check(context: Context) {
        on = try {
            val ours = isConsole(context) && Build.VERSION.SDK_INT >= 31
            val safe = ours && decide(context)
            if (ours && !safe) noteFalls(context)
            safe
        } catch (e: RuntimeException) {
            Log.w("Valhalla", "no safe start", e)
            false
        }
    }

    /**
     * Home that breaks while starting gets Android's "keeps stopping" box, and
     * nothing more happens until somebody answers it. Leaving by ourselves
     * instead makes Android open home again at once, and the count goes on.
     */
    private fun noteFalls(context: Context) = Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        try {
            Log.e("Valhalla", "fell on ${thread.name}", error)
            noteFall(context)
        } finally {
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }

    internal fun noteFall(context: Context) {
        val falls = noted(context) + System.currentTimeMillis()
        prefs(context).edit(commit = true) { putString("falls", falls.takeLast(LIMIT).joinToString(",")) }
    }

    private fun noted(context: Context) = prefs(context).getString("falls", null).orEmpty().split(",").mapNotNull { it.toLongOrNull() }

    private fun decide(context: Context): Boolean {
        val prefs = prefs(context)
        val version = version(context)
        if (prefs.contains("off")) {
            if (prefs.getLong("off", 0) == version) return true
            again(context)
            return false
        }
        val since = maxOf(prefs.getLong("tried", 0), System.currentTimeMillis() - WINDOW_MS)
        val falls = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(context.packageName, 0, 10).count { it.reason in FALLS && it.timestamp > since } + noted(context).count { it > since }
        if (falls < LIMIT) return false
        Log.w("Valhalla", "$falls falls in a row: safe start")
        return prefs.edit().putLong("off", version).commit()
    }

    /**
     * LineageOS's home takes over. Only when asked: Android opens the new home at
     * once, over whatever is on the screen.
     */
    fun stepAside(context: Context) {
        enable(context, ICON, true)
        enable(context, MainActivity::class.java.name, false)
    }

    /** Android's own power menu: ours needs a launcher that works. */
    fun releaseButton(context: Context) {
        try {
            Settings.Global.putInt(context.contentResolver, "power_button_long_press", 1)
        } catch (e: SecurityException) {
            Log.w("Valhalla", "power button", e)
        }
    }

    /** Valhalla is home again, with the count from zero. */
    fun again(context: Context) {
        on = false // or home, opening in this same process, would come straight back here
        prefs(context).edit(commit = true) {
            remove("off")
            remove("falls")
            putLong("tried", System.currentTimeMillis())
        }
        enable(context, MainActivity::class.java.name, true)
        enable(context, ICON, false)
    }

    private fun enable(context: Context, name: String, on: Boolean) = context.packageManager.setComponentEnabledSetting(
        ComponentName(context.packageName, name),
        if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT.takeIf { name != ICON } ?: PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
    )

    private const val ICON = "org.valhallaos.launcher.lock.SafeIcon"
    private val FALLS = setOf(
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    )
}

/** Plain views and nothing of the launcher's own: whatever broke there must not break this. */
class SafeActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (SafeStart.on) SafeStart.releaseButton(this)
        val dp = resources.displayMetrics.density
        fun button(text: String, act: () -> Unit) = Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 18f
            setOnClickListener { act() }
        }
        val first = button("Tentar abrir o Valhalla de novo") {
            SafeStart.again(this)
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finishAndRemoveTask()
            // The next start must be a whole one: this process skipped half of it.
            window.decorView.postDelayed({ Process.killProcess(Process.myPid()) }, 300)
        }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding((48 * dp).toInt(), (24 * dp).toInt(), (48 * dp).toInt(), (24 * dp).toInt())
                addView(text("O Valhalla fechou várias vezes seguidas", 24f))
                addView(text("Seus jogos e saves continuam no lugar. Se tentar de novo não resolver, use a tela inicial da LineageOS: o ícone Valhalla OS, na lista de apps dela, traz você de volta aqui.", 16f))
                addView(first)
                addView(button("Usar a tela inicial da LineageOS") {
                    SafeStart.stepAside(this@SafeActivity)
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    finish()
                })
                addView(button("Ajustes do Android") { startActivity(Intent(Settings.ACTION_SETTINGS)) })
            },
        )
        first.requestFocus()
    }

    private fun text(words: String, size: Float): View = TextView(this).apply {
        text = words
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, (16 * resources.displayMetrics.density).toInt())
    }
}
