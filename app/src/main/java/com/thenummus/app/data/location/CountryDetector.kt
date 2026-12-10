package com.thenummus.app.data.location

import android.content.Context
import android.telephony.TelephonyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which country the phone is in, without any permission: the mobile network it's on (which
 * changes when you land abroad), then the SIM's country. Null when neither is known.
 */
@Singleton
class CountryDetector @Inject constructor(@ApplicationContext private val context: Context) {

    /** ISO code like "IN" from the network or SIM, or null. */
    fun fromNetwork(): String? {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return null
        return listOf(
            runCatching { tm.networkCountryIso }.getOrNull(),
            runCatching { tm.simCountryIso }.getOrNull(),
        ).firstNotNullOfOrNull { it?.trim()?.uppercase()?.takeIf { cc -> cc.length == 2 } }
    }

    /** For setup: the network or SIM country, else the phone's region setting. */
    fun bestGuess(): String? = fromNetwork() ?: Locale.getDefault().country.takeIf { it.length == 2 }
}
