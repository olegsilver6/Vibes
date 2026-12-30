package com.vibex.vibes.data.jacred

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class JacRedResponse(
    @SerialName("Results") val results: List<JacRedResult> = emptyList()
)

@Serializable
data class JacRedResult(
    @SerialName("Title") val title: String = "",
    @SerialName("Tracker") val tracker: String = "",
    @SerialName("Details") val details: String? = null,
    @SerialName("Seeders") val seeders: Int = 0,
    @SerialName("Peers") val peers: Int = 0,
    @SerialName("Size") val sizeRaw: Double = 0.0,
    @SerialName("MagnetUri") val magnetUri: String? = null,
    @SerialName("Link") val link: String? = null,
    @SerialName("PublishDate") val publishDate: String? = null,
    val ffprobe: List<FfStream>? = null
) {
    val size: Long
        get() = sizeRaw.toLong()

    val resolvedLink: String?
        get() = magnetUri?.takeIf { it.isNotBlank() } ?: link?.takeIf { it.isNotBlank() }

    val uniqueKey: String
        get() = resolvedLink ?: title
}

@Serializable
data class FfStream(
    val index: Int = 0,
    @SerialName("codec_type") val codecType: String = "",
    @SerialName("codec_name") val codecName: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val channels: Int = 0,
    @SerialName("channel_layout") val channelLayout: String? = null,
    val tags: FfTags? = null
)

@Serializable
data class FfTags(
    val language: String? = null,
    val title: String? = null
)
