package com.yanis.arc.data

/** Une vraie communication : message, mail ou appel. Le chargement, les mises à jour et les services en cours n'en sont pas. Pur : testable. */
object Comms {
    private val kinds = setOf("msg", "email", "call", "missed_call", "voicemail")
    private val apps = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.facebook.orca", "com.instagram.android", "com.snapchat.android",
        "com.discord", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.google.android.gm",
        "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail", "com.samsung.android.email.provider")
    private val system = setOf("android", "com.android.systemui", "com.yanis.arc")

    fun isReal(pkg: String, category: String, persistent: Boolean, groupSummary: Boolean): Boolean = when {
        groupSummary || pkg in system -> false
        category == "call" -> true
        persistent -> false
        else -> category in kinds || pkg in apps
    }
}
