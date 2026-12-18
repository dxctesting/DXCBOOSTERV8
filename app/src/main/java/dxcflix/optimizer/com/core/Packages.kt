package dxcflix.optimizer.com.core

import android.app.WallpaperManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import dxcflix.optimizer.com.shell.ShizukuManager

data class AppInfo(val pkg: String, val label: String)

class Packages(private val context: Context) {

    private val pm get() = context.packageManager

    fun launchable(): List<AppInfo> {
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    /** Preinstalled apps that have a launcher icon (YouTube, Maps...). Services are never included. */
    fun systemLaunchable(): List<String> = launchable().map { it.pkg }.filter { pkg ->
        runCatching { pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
    }

    /** Game mode commands only work for apps that declare android:appCategory="game". */
    @Suppress("DEPRECATION")
    fun isGame(pkg: String): Boolean = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        info.category == ApplicationInfo.CATEGORY_GAME ||
            (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }.getOrDefault(false)

    fun installed(pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess

    fun label(pkg: String): String = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun uid(pkg: String): Int? = runCatching { pm.getApplicationInfo(pkg, 0).uid }.getOrNull()

    /** Packages the RAM optimizer must never stop. */
    fun protectedPackages(): Set<String> {
        val set = mutableSetOf(context.packageName, ShizukuManager.SHIZUKU_PACKAGE)
        fun add(block: () -> Unit) = runCatching(block)
        set += CORE
        add {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore("/")?.let { set += it }
        }
        // Stopping a VPN app would drop the connection in the middle of a match.
        add {
            pm.queryIntentServices(Intent("android.net.VpnService"), 0)
                .forEach { set += it.serviceInfo.packageName }
        }
        add {
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm.enabledInputMethodList.forEach { set += it.packageName }
        }
        add {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
                .forEach { set += it.activityInfo.packageName }
        }
        // Services the user depends on: accessibility, notification access (watches), autofill, VPN, assistant.
        for (key in listOf(
            "enabled_accessibility_services", "enabled_notification_listeners",
            "autofill_service", "assistant", "voice_interaction_service", "always_on_vpn_app"
        )) add {
            Settings.Secure.getString(context.contentResolver, key)
                ?.split(":")?.map { it.substringBefore("/") }
                ?.filter { it.isNotBlank() }?.let { set += it }
        }
        add { context.getSystemService(TelecomManager::class.java).defaultDialerPackage?.let { set += it } }
        add { Telephony.Sms.getDefaultSmsPackage(context)?.let { set += it } }
        add { WallpaperManager.getInstance(context).wallpaperInfo?.packageName?.let { set += it } }
        add {
            context.getSystemService(DevicePolicyManager::class.java)
                .activeAdmins?.forEach { set += it.packageName }
        }
        add {
            val alarm = Intent("android.intent.action.SHOW_ALARMS")
            pm.resolveActivity(alarm, 0)?.let { set += it.activityInfo.packageName }
        }
        add {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            pm.resolveActivity(web, 0)?.let { set += it.activityInfo.packageName }
        }
        return set
    }

    companion object {
        private val VALID = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
        private val CORE = setOf(
            "android", "com.google.android.gms", "com.google.android.gsf",
            "com.google.android.ext.services", "com.google.android.permissioncontroller",
            "com.google.android.webview", "com.google.android.as", "com.google.android.apps.wellbeing"
        )
        private val CORE_PREFIXES = listOf("com.android.", "com.google.android.overlay.")

        /** Hard block, independent of any list the user or the ROM provides. */
        fun isCore(pkg: String) = pkg in CORE || CORE_PREFIXES.any { pkg.startsWith(it) }

        /** Package names are interpolated into shell scripts, so they are validated first. */
        fun valid(pkg: String) = VALID.matches(pkg)
    }
}
