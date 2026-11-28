package com.you.plot.core.data.network

// Carries an Edge Function HTTP status and its stable error code.
class BeaconApiException(val statusCode: Int, val errorCode: String) : Exception(errorCode)
