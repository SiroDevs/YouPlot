package com.you.plot.core.data.repos

import android.content.Context
import androidx.core.content.edit
import com.you.plot.core.common.utils.PrefConstants
import com.you.plot.core.domain.entity.BeaconChatMode
import com.you.plot.core.domain.entity.BeaconSetupPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesRepo @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs =
        context.getSharedPreferences(PrefConstants.PREFERENCE_FILE, Context.MODE_PRIVATE)

    var appThemeMode: ThemeMode
        get() = ThemeMode.valueOf(
            prefs.getString(PrefConstants.THEME_MODE, ThemeMode.SYSTEM.name)
                ?: ThemeMode.SYSTEM.name
        )
        set(value) = prefs.edit { putString(PrefConstants.THEME_MODE, value.name) }

    var installDate: Long
        get() = prefs.getLong(PrefConstants.INSTALL_DATE, 0L)
        set(value) = prefs.edit { putLong(PrefConstants.INSTALL_DATE, value) }

    var lastAppOpenTime: Long
        get() = prefs.getLong(PrefConstants.LAST_APP_OPEN_TIME, 0L)
        set(value) = prefs.edit { putLong(PrefConstants.LAST_APP_OPEN_TIME, value) }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(PrefConstants.NOTIFICATIONS_ENABLED, true)
        set(value) = prefs.edit { putBoolean(PrefConstants.NOTIFICATIONS_ENABLED, value) }

    var distanceUnitMetric: Boolean
        get() = prefs.getBoolean(PrefConstants.DISTANCE_UNIT_METRIC, true)
        set(value) = prefs.edit { putBoolean(PrefConstants.DISTANCE_UNIT_METRIC, value) }

    var defaultSport: String
        get() = prefs.getString(PrefConstants.DEFAULT_SPORT, "RUNNING") ?: "RUNNING"
        set(value) = prefs.edit { putString(PrefConstants.DEFAULT_SPORT, value) }

    var usePaceForRunWalk: Boolean
        get() = prefs.getBoolean(PrefConstants.USE_PACE_FOR_RUN_WALK, true)
        set(value) = prefs.edit { putBoolean(PrefConstants.USE_PACE_FOR_RUN_WALK, value) }

    var beaconAlias: String
        get() = prefs.getString(PrefConstants.BEACON_ALIAS, "") ?: ""
        set(value) = prefs.edit { putString(PrefConstants.BEACON_ALIAS, value) }

    var beaconDelaySeconds: Int
        get() = prefs.getInt(PrefConstants.BEACON_DELAY_SECONDS, 0)
        set(value) = prefs.edit { putInt(PrefConstants.BEACON_DELAY_SECONDS, value) }

    var beaconExpiresInHours: Int
        get() = prefs.getInt(PrefConstants.BEACON_EXPIRES_IN_HOURS, 24).coerceIn(1, 168)
        set(value) = prefs.edit { putInt(PrefConstants.BEACON_EXPIRES_IN_HOURS, value.coerceIn(1, 168)) }

    var beaconShowSpeed: Boolean
        get() = prefs.getBoolean(PrefConstants.BEACON_SHOW_SPEED, true)
        set(value) = prefs.edit { putBoolean(PrefConstants.BEACON_SHOW_SPEED, value) }

    var beaconChatMode: String
        get() = prefs.getString(PrefConstants.BEACON_CHAT_MODE, "members") ?: "members"
        set(value) = prefs.edit { putString(PrefConstants.BEACON_CHAT_MODE, value) }

    var beaconSetupPreferences: BeaconSetupPreferences
        get() = BeaconSetupPreferences(
            alias = beaconAlias,
            delaySeconds = beaconDelaySeconds,
            showSpeed = beaconShowSpeed,
            expiresInHours = beaconExpiresInHours,
            chatMode = BeaconChatMode.entries.firstOrNull { it.value == beaconChatMode } ?: BeaconChatMode.MEMBERS,
        )
        set(value) {
            beaconAlias = value.alias
            beaconDelaySeconds = value.delaySeconds
            beaconExpiresInHours = value.expiresInHours
            beaconShowSpeed = value.showSpeed
            beaconChatMode = value.chatMode.value
        }

    fun getSpeedMin(sport: com.you.plot.core.common.entity.SportType): Float =
        prefs.getFloat("speed_min_${sport.name}", 0f)
    fun getSpeedMax(sport: com.you.plot.core.common.entity.SportType): Float =
        prefs.getFloat("speed_max_${sport.name}", 0f)
    fun setSpeedMin(sport: com.you.plot.core.common.entity.SportType, v: Float) =
        prefs.edit { putFloat("speed_min_${sport.name}", v) }
    fun setSpeedMax(sport: com.you.plot.core.common.entity.SportType, v: Float) =
        prefs.edit { putFloat("speed_max_${sport.name}", v) }
}
