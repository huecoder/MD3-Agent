package dev.huecoder.md3agent.net

import okhttp3.Request

fun Char.fitsHeaderName(): Boolean = this in '!'..'~'

fun Char.fitsHeaderValue(): Boolean = this in ' '..'~'

fun Request.Builder.userHeader(name: String, value: String, failure: (String) -> Exception): Request.Builder = try {
    header(name, value)
} catch (e: IllegalArgumentException) {
    throw failure("Header \"$name\" cannot be sent: use Latin characters only, without spaces in the name")
}
