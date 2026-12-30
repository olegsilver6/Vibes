package com.vibex.vibes.data.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbPagedResponse(
    val page: Int = 1,
    val results: List<TmdbItem> = emptyList(),
    @SerialName("total_pages") val totalPages: Int = 1
)

@Serializable
data class TmdbItem(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null
) {
    val isTv: Boolean
        get() = mediaType == "tv" || (mediaType == null && name != null && title == null)

    val resolvedMediaType: String
        get() = if (isTv) "tv" else "movie"

    val mediaKey: String
        get() = "$resolvedMediaType:$id"

    val displayTitle: String
        get() = (title ?: name ?: originalTitle ?: originalName ?: "").trim()

    val displayOriginalTitle: String
        get() = (originalTitle ?: originalName ?: title ?: name ?: "").trim()

    val year: String
        get() = (releaseDate ?: firstAirDate ?: "").take(4)
}

@Serializable
data class TmdbGenre(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
data class TmdbCountry(
    @SerialName("iso_3166_1") val iso: String = "",
    val name: String = ""
)

@Serializable
data class TmdbSeason(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null
)

@Serializable
data class TmdbEpisode(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String = "",
    val overview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
data class TmdbSeasonDetails(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    val episodes: List<TmdbEpisode> = emptyList()
)

@Serializable
data class TmdbCastMember(
    val id: Int = 0,
    val name: String = "",
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null
)

@Serializable
data class TmdbCrewMember(
    val id: Int = 0,
    val name: String = "",
    val job: String = "",
    val department: String = ""
)

@Serializable
data class TmdbCreator(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
data class TmdbCredits(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList()
)

@Serializable
data class TmdbImage(
    @SerialName("file_path") val filePath: String = "",
    @SerialName("iso_639_1") val iso6391: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
data class TmdbImages(
    val logos: List<TmdbImage> = emptyList()
) {
    val bestLogoPath: String?
        get() {
            val valid = logos.filter { !it.filePath.endsWith(".svg", ignoreCase = true) }
            val ru = valid.filter { it.iso6391 == "ru" }.maxByOrNull { it.voteAverage }
            if (ru != null) return ru.filePath
            val en = valid.filter { it.iso6391 == "en" }.maxByOrNull { it.voteAverage }
            if (en != null) return en.filePath
            return valid.maxByOrNull { it.voteAverage }?.filePath
        }
}

@Serializable
data class TmdbExternalIds(
    @SerialName("imdb_id") val imdbId: String? = null
)

@Serializable
data class TmdbTvAirStatus(
    val id: Int = 0,
    val status: String? = null,
    val seasons: List<TmdbSeason> = emptyList(),
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbEpisode? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisode? = null
)

@Serializable
data class TmdbDetails(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val status: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 0,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
    @SerialName("original_language") val originalLanguage: String? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbCountry> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),
    val seasons: List<TmdbSeason> = emptyList(),
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbEpisode? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisode? = null,
    val credits: TmdbCredits = TmdbCredits(),
    val recommendations: TmdbPagedResponse = TmdbPagedResponse(),
    val similar: TmdbPagedResponse = TmdbPagedResponse(),
    val images: TmdbImages = TmdbImages(),
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null
) {
    val isTv: Boolean
        get() = numberOfSeasons > 0 || (name != null && title == null)

    val mediaType: String
        get() = if (isTv) "tv" else "movie"

    val mediaKey: String
        get() = "$mediaType:$id"

    val displayTitle: String
        get() = (title ?: name ?: originalTitle ?: originalName ?: "").trim()

    val displayOriginalTitle: String
        get() = (originalTitle ?: originalName ?: title ?: name ?: "").trim()

    val year: String
        get() = (releaseDate ?: firstAirDate ?: "").take(4)

    val avgRuntimeMinutes: Int
        get() = runtime ?: episodeRunTime.firstOrNull() ?: if (isTv) 45 else 100

    val bestLogoPath: String?
        get() = images.bestLogoPath

    val directors: List<String>
        get() = credits.crew
            .filter { it.job.equals("Director", ignoreCase = true) }
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    val creators: List<String>
        get() = createdBy
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    val countryEntries: List<Pair<String, String>>
        get() = if (productionCountries.isNotEmpty()) {
            productionCountries.mapNotNull { c ->
                val iso = c.iso.trim().uppercase()
                val name = c.name.trim()
                if (iso.isNotEmpty() || name.isNotEmpty()) iso to name else null
            }.distinctBy { it.first.ifEmpty { it.second } }
        } else {
            originCountry
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .map { it to "" }
        }

    fun toTvAirStatus(): TmdbTvAirStatus = TmdbTvAirStatus(
        id = id,
        status = status,
        seasons = seasons,
        lastEpisodeToAir = lastEpisodeToAir,
        nextEpisodeToAir = nextEpisodeToAir
    )

    fun toItem(): TmdbItem = TmdbItem(
        id = id,
        mediaType = mediaType,
        title = title,
        name = name,
        originalTitle = originalTitle,
        originalName = originalName,
        overview = overview,
        posterPath = posterPath,
        backdropPath = backdropPath,
        releaseDate = releaseDate,
        firstAirDate = firstAirDate,
        voteAverage = voteAverage,
        voteCount = voteCount,
        genreIds = genres.map { it.id },
        originalLanguage = originalLanguage
    )
}
