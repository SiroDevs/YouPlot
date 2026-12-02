package com.you.plot.core.common.utils

import org.osmdroid.util.GeoPoint

object AppConstants {
    const val APP_TITLE = "YouPlot"
    const val APP_TAGLINE = "Plot Your Next Adventure"
    const val APP_CREDITS = "© Siro Fits Ke"
    const val SUPPORT_EMAIL = "sirofits@gmail.com"
    const val APP_VERSION = "1.0.2"
    const val YOUPLOT_WEB_URL = "https://you-plot.vercel.web"
}

object MapConstants {
    val KENYA_CENTER = GeoPoint(-0.0236, 37.9062)
    const val COUNTRY_ZOOM = 7.5
    const val CITY_ZOOM = 13.0
    const val WAYPOINT_ZOOM = 12.0
    const val COLOR_START = 0xFF43A047.toInt()
    const val COLOR_END = 0xFFE53935.toInt()
    const val COLOR_WAYPOINT = 0xFF1E88E5.toInt()
    const val COLOR_TURN = 0xFFFF8F00.toInt()

    val CANDIDATE_COLORS = listOf(0xFF2196F3L, 0xFFE91E63L, 0xFF4CAF50L, 0xFFFF9800L)

    const val NOMINATIM_BASE = "https://nominatim.openstreetmap.org/"
    const val PHOTON_BASE = "https://photon.komoot.io"
    const val OSRM_ROUTER = "https://router.project-osrm.org/route/v1/driving"

    // Elevation providers, tried in this order. Both are free, keyless and accept 100 points per call.
    const val ELEVATION_OPEN_METEO = "https://api.open-meteo.com/v1/elevation"
    const val ELEVATION_OPEN_TOPO_DATA = "https://api.opentopodata.org/v1/srtm30m"
    const val ELEVATION_MAX_POINTS = 100
}

object PrefConstants {
    const val PREFERENCE_FILE = "youplot_pref"
    const val THEME_MODE = "theme_mode"
    const val INSTALL_DATE = "install_date"
    const val LAST_APP_OPEN_TIME = "lastAppOpenTime"
    const val NOTIFICATIONS_ENABLED = "notifications_enabled"
    const val DISTANCE_UNIT_METRIC = "distance_unit_metric"
    const val DEFAULT_SPORT = "default_sport"
    const val USE_PACE_FOR_RUN_WALK = "use_pace_for_run_walk"
    const val BEACON_ALIAS = "beacon_alias"
    const val BEACON_DELAY_SECONDS = "beacon_delay_seconds"
    const val BEACON_EXPIRES_IN_HOURS = "beacon_expires_in_hours"
    const val BEACON_SHOW_SPEED = "beacon_show_speed"
    const val BEACON_CHAT_MODE = "beacon_chat_mode"
}

object NotifConstants {
    const val CHANNEL_TRACKING_ID = "youplot_tracking"
    const val CHANNEL_TRACKING_NAME = "Activity Tracking"
    const val CHANNEL_BEACON_REMINDER_ID = "youplot_beacon_reminders"
    const val NOTIF_TRACKING_ID = 1001
    const val NOTIF_BEACON_ID = 1002
    const val NOTIF_BEACON_REPLY_ID = 1003
    const val NOTIF_BEACON_REMINDER_ID = 1004
}

object Routes {
    const val DASHBOARD = "dashboard"

    // Route screens
    const val ROUTE_LIST = "route/list"
    const val ROUTE_DETAIL = "route/detail/{routeId}"
    const val ROUTE_EDIT = "route/edit/{routeId}"
    const val ROUTE_PLOTTER = "route/plot?startPointId={startPointId}"

    // Plan screens
    const val PLAN_LIST = "plan/list"
    const val PLAN_CREATE = "plan/create"
    const val PLAN_CREATE_FOR_ROUTE = "plan/create/{routeId}"
    const val PLAN_DETAIL = "plan/detail/{planId}"

    // Start points
    const val START_POINT_LIST = "startpoint/list"
    const val START_POINT_ADD = "startpoint/form/0"
    const val START_POINT_EDIT = "startpoint/form/{startPointId}"

    // Trash bin
    const val TRASH_BIN = "trashbin"

    // Tracker
    const val TRACKER = "tracker/{planId}"

    // Settings / extras
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val HELP_FEEDBACK = "help_feedback"
    const val BEACON_VIEWER = "beacon/viewer"

    // Helpers — always use these in navController.navigate(), never build strings manually
    fun routeDetail(routeId: Long) = "route/detail/$routeId"
    fun routeEdit(routeId: Long) = "route/edit/$routeId"
    fun planDetail(planId: Long) = "plan/detail/$planId"
    fun planCreateForRoute(routeId: Long) = "plan/create/$routeId"
    fun startPointEdit(id: Long) = "startpoint/form/$id"
    fun tracker(planId: Long) = "tracker/$planId"

    /** Opens the plotter; if [startPointId] is non-zero, pre-fills the start point. */
    fun routePlotter(startPointId: Long = 0L): String =
        if (startPointId > 0L) "route/plot?startPointId=$startPointId" else "route/plot"
}
