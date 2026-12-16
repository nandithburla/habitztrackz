package com.habitztrackz.app.alarm

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * Everything Android (and some phone makers) must allow before an alarm can take over the screen.
 *
 * Xiaomi / Redmi / POCO (MIUI, HyperOS) add their own switches on top of Android's: without
 * "Open new windows while running in the background" the system silently shows a full-screen alarm as a
 * plain notification, and its own "Full screen notifications" switch will not stay on.
 */
object AlarmPermissions {

    // MIUI / HyperOS app-ops (not public API; read by reflection, null when the phone does not have them).
    private const val OP_MIUI_BACKGROUND_START_ACTIVITY = 10021
    private const val OP_MIUI_SHOW_WHEN_LOCKED = 10020

    val isXiaomi: Boolean
        get() = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco") ||
            Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

    /** Android 14+: the user can turn full-screen alarms off per app. */
    fun fullScreenAllowed(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
        } else {
            true
        }

    /** "Display over other apps": lets the alarm fill the screen even while the phone is in use. */
    fun overlayAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Xiaomi's "Open new windows while running in the background"; null when unknown or not a Xiaomi phone. */
    fun xiaomiBackgroundWindowsAllowed(context: Context): Boolean? = miuiOp(context, OP_MIUI_BACKGROUND_START_ACTIVITY)

    /** Xiaomi's "Show on lock screen"; null when unknown or not a Xiaomi phone. */
    fun xiaomiLockScreenAllowed(context: Context): Boolean? = miuiOp(context, OP_MIUI_SHOW_WHEN_LOCKED)

    private fun miuiOp(context: Context, op: Int): Boolean? {
        if (!isXiaomi) return null
        return runCatching {
            val ops = context.getSystemService(AppOpsManager::class.java) ?: return null
            val check = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java
            )
            (check.invoke(ops, op, Process.myUid(), context.packageName) as Int) == AppOpsManager.MODE_ALLOWED
        }.getOrNull()
    }

    /** True when every switch this phone has for full-screen alarms is on. */
    fun allRequiredAllowed(context: Context): Boolean =
        fullScreenAllowed(context) &&
            xiaomiBackgroundWindowsAllowed(context) != false &&
            xiaomiLockScreenAllowed(context) != false

    fun openFullScreenSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            start(context, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
        } else {
            openAppDetails(context)
        }
    }

    fun openOverlaySettings(context: Context) {
        start(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
    }

    /** Xiaomi's "Other permissions" page for this app, where the background-window and lock-screen switches live. */
    fun openXiaomiPermissions(context: Context) {
        val pkg = context.packageName
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            ).putExtra("extra_pkgname", pkg),
            Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(
                ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
            ).putExtra("extra_pkgname", pkg),
            Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", pkg)
        )
        if (candidates.none { start(context, it) }) openAppDetails(context)
    }

    private fun openAppDetails(context: Context) {
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }

    private fun start(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
