package com.smarttvsafety.app

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * The app is Arabic and the manifest declares android:supportsRtl="true", so a real device mirrors
 * the whole tree. Paparazzi's synthetic context is built with locale "ar" and layoutDirection RTL,
 * but it does not carry FLAG_SUPPORTS_RTL, so Android resolves nothing to RTL and every render comes
 * out in LTR geometry. Setting the same flag the manifest sets, before any view is built, makes the
 * snapshot follow the same rules the device follows.
 */
internal fun Context.withRtlSupport(): Context {
    applicationInfo.flags = applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
    return this
}
