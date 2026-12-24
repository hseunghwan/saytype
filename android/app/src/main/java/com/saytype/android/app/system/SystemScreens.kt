package com.saytype.android.app.system

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

object SystemScreens {
    fun keyboards(context: Context) = context.open(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))

    fun keyboardPicker(context: Context) = context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    fun appInfo(context: Context) = context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, context.packageUri()))

    fun overlay(context: Context) = context.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, context.packageUri()))

    fun accessibility(context: Context) = context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    @SuppressLint("BatteryLife")
    fun battery(context: Context) = context.open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, context.packageUri()))

    private fun Context.packageUri() = Uri.fromParts("package", packageName, null)

    private fun Context.open(intent: Intent) = try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
