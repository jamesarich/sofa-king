package dev.jamesrich.sofaking.data

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.HttpRequestBuilder

internal actual val httpEngine: HttpClientEngineFactory<*> = OkHttp

internal actual val engineFailsWithErrors: Boolean = false

internal actual fun HttpRequestBuilder.outliveThePage() = Unit
