package com.smarttvsafety.app

/** Why a download stopped. Each one has a plain Arabic sentence the screen can show. */
enum class DownloadFailure(val message: String) {
    NETWORK("الشبكة قطعت أو مفيش إنترنت. جرّب تاني، والتنزيل هيكمل من المكان اللي وقف عنده."),
    SERVER("السيرفر رفض الطلب دلوقتي. استنى شوية وجرّب تاني."),
    DISK("مفيش مساحة كفاية على الجهاز. فضّي شوية وجرّب تاني."),
    VERIFY("الملف اللي نزل مش مطابق للبصمة، فاتمسح. جرّب تاني."),
    INCOMPATIBLE("الملف نزل بس مش مناسب للنسخة اللي على الجهاز ده."),
    UNKNOWN("حصلت مشكلة أثناء التنزيل. جرّب تاني."),
}

/**
 * What the update screen shows while a download runs and when it ends. Pure data so the screen
 * can be rendered in tests and so the wording lives in one place.
 */
sealed interface UpdateProgressUi {
    val version: String
    val title: String
    val detail: String

    data class Downloading(
        override val version: String,
        val bytes: Long = 0L,
        val total: Long = 0L,
        val bytesPerSecond: Long = 0L,
        val waitingForNetwork: Boolean = false,
    ) : UpdateProgressUi {
        /** Bytes actually written, so a value from the download loop can never paint past the bar. */
        val shown: Int get() = TransferFormat.percent(bytes, total)
        /** «١٢٫٤ ميجا من ٥٧٫٣ ميجا · ١٫٢ ميجا/ث» */
        val figures: String get() = TransferFormat.downloadedOfTotal(bytes, total) + " · " + TransferFormat.speed(bytesPerSecond)
        override val title get() = "بنزّل التحديث"
        override val detail get() = if (waitingForNetwork) {
            "الشبكة قطعت. بنستنى ترجع وبنكمل من نفس المكان، من غير ما نبدأ من الأول."
        } else {
            "استنى لما التحديث يخلص. متقفلش التطبيق ومتطفيش الشبكة."
        }
    }

    data class Ready(override val version: String) : UpdateProgressUi {
        override val title get() = "التحديث تم بنجاح"
        // The version is already on the line above; the detail only says what to do next.
        override val detail get() = "جاهزة. اضغط عشان تفتحها وتثبتها."
    }

    data class Failed(override val version: String, val failure: DownloadFailure) : UpdateProgressUi {
        override val title get() = "التحديث مكملش"
        override val detail get() = failure.message
    }
}
