package com.safelayer.network

import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Url

interface SafetyApi {
    @POST suspend fun post(@Url path: String, @Header("Authorization") authorization: String, @Body body: JsonObject): JsonObject
    @DELETE suspend fun delete(@Url path: String, @Header("Authorization") authorization: String)
}
