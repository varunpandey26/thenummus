package com.thenummus.app.data.location

import android.content.Context
import android.telephony.TelephonyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which country the phone is in: without any permission, the mobile network it's on (which changes
 * when you land abroad); with permission, approximate location when there's no network.
 */
/** Where the phone is, as WhereYouAre needs it; faked in tests. */
interface CountrySource {
    fun fromNetwork(): String?
    fun hasLocationPermission(): Boolean
    fun fromLocation(): String?
}

@Singleton
class CountryDetector @Inject constructor(@ApplicationContext private val context: Context) : CountrySource {

    private val tm get() = context.getSystemService(TelephonyManager::class.java)

    private fun clean(cc: String?) = cc?.trim()?.uppercase()?.takeIf { it.length == 2 }

    /** ISO code like "IN" of the mobile network the phone is on now, or null (no signal, Wi-Fi only, no SIM). */
    override fun fromNetwork(): String? = clean(runCatching { tm?.networkCountryIso }.getOrNull())

    /** Where the SIM is from. Only a guess at setup: abroad it still says home. */
    private fun fromSim(): String? = clean(runCatching { tm?.simCountryIso }.getOrNull())

    override fun hasLocationPermission(): Boolean =
        context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * The country of the phone's last known approximate location, or null (no permission, no fix, or
     * no geocoder). Blocking: call off the main thread. The location itself is never stored or sent
     * anywhere by the app; Android's geocoder turns it into a country.
     */
    @Suppress("DEPRECATION")
    override fun fromLocation(): String? {
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(android.location.LocationManager::class.java) ?: return null
        val fix = listOf(android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER, android.location.LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time } ?: return null
        if (!android.location.Geocoder.isPresent()) return null
        return runCatching {
            android.location.Geocoder(context, Locale.ENGLISH).getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()?.countryCode
        }.getOrNull()?.uppercase()?.takeIf { it.length == 2 }
    }

    /** For setup: the network, then SIM country, else the phone's region setting. */
    fun bestGuess(): String? = fromNetwork() ?: fromSim() ?: Locale.getDefault().country.takeIf { it.length == 2 }
}
