package dev.jamesrich.sofaking.data

import io.ktor.client.fetchOptions
import io.ktor.client.request.HttpRequestBuilder

internal actual fun HttpRequestBuilder.outliveThePage() = fetchOptions { keepalive = true }
