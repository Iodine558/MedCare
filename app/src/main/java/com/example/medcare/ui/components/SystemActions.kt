package com.example.medcare.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

const val MEDCARE_HOTLINE = "1900 8866"

fun Context.dialHotline() = openOrExplain(
    Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + MEDCARE_HOTLINE.replace(" ", ""))),
    "Máy này không gọi điện được. Hãy gọi $MEDCARE_HOTLINE từ máy khác."
)

/** Mở bản đồ theo tên và địa chỉ, để ứng dụng bản đồ tự xác định vị trí chính xác. */
fun Context.openDirections(destination: String) = openOrExplain(
    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination))),
    "Máy này chưa có ứng dụng bản đồ hoặc trình duyệt."
)

fun Context.sendFeedbackEmail() = openOrExplain(
    Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:it-support@medcare.vn"))
        .putExtra(Intent.EXTRA_SUBJECT, "Góp ý ứng dụng MedCare"),
    "Chưa có ứng dụng email. Hãy gọi $MEDCARE_HOTLINE để góp ý."
)

fun Context.openNotificationSettings() = openOrExplain(
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
    },
    "Không mở được cài đặt thông báo trên máy này."
)

private fun Context.openOrExplain(intent: Intent, fallback: String) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, fallback, Toast.LENGTH_LONG).show()
    }
}
