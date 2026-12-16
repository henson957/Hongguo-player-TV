// SPDX-License-Identifier: GPL-3.0-only
package com.hgtv.star.core

internal fun String.toMediaType(): okhttp3.MediaType = requireNotNull(okhttp3.MediaType.parse(this))
internal fun ByteArray.toRequestBody(mediaType: okhttp3.MediaType): okhttp3.RequestBody = okhttp3.RequestBody.create(mediaType, this)
internal fun String.toRequestBody(mediaType: okhttp3.MediaType): okhttp3.RequestBody = okhttp3.RequestBody.create(mediaType, this)
