package org.tvtorrentplayer.tv.update

import okhttp3.OkHttpClient

internal fun updateHttpBuilder() = OkHttpClient.Builder().addInterceptor { chain ->
    val request = chain.request()
    val loopback = request.url.newBuilder().scheme("http").host("127.0.0.1").port(18765).build()
    chain.proceed(request.newBuilder().url(loopback).build())
}
