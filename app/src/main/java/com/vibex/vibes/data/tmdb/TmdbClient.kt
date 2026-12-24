package com.vibex.vibes.data.tmdb

import android.util.Log
import android.util.LruCache
import com.vibex.vibes.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class TmdbClient(
    private val settingsRepository: SettingsRepository,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
) {

    private val detailsCache = LruCache<String, TmdbDetails>(60)
    private val seasonCache = LruCache<String, TmdbSeasonDetails>(80)
    private val logoPathCache = LruCache<String, String>(120)

    private suspend fun apiBase(): String {
        val proxy = settingsRepository.current().tmdbProxyUrl
        return if (proxy.isNotBlank()) "$proxy/https://api.themoviedb.org/3/"
        else "https://api.themoviedb.org/3/"
    }

    suspend fun imageUrl(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        val proxy = settingsRepository.current().tmdbProxyUrl
        val direct = "https://image.tmdb.org/t/p/$size$path"
        return if (proxy.isNotBlank()) "$proxy/$direct" else direct
    }

    fun imageUrlSync(path: String?, size: String = "w500", proxyUrl: String = ""): String? {
        if (path.isNullOrBlank()) return null
        val direct = "https://image.tmdb.org/t/p/$size$path"
        return if (proxyUrl.isNotBlank()) "$proxyUrl/$direct" else direct
    }

    private suspend inline fun <reified T> get(pathAndQuery: String): T? =
        withContext(Dispatchers.IO) {
            val base = apiBase()
            val sep = if (pathAndQuery.contains("?")) "&" else "?"
            val url = "$base$pathAndQuery${sep}api_key=$API_KEY"
            runCatching {
                val req = Request.Builder().url(url).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        Log.w("TmdbClient", "HTTP ${resp.code} for $pathAndQuery")
                        return@use null
                    }
                    val body = resp.body?.string() ?: return@use null
                    json.decodeFromString<T>(body)
                }
            }.onFailure { err ->
                Log.w("TmdbClient", "Request failed for $pathAndQuery: ${err::class.java.simpleName}: ${err.message}")
            }.getOrNull()
        }

    suspend fun trendingAll(strict: Boolean = true): List<TmdbItem> {
        val raw = get<TmdbPagedResponse>("trending/all/week?language=ru-RU")
            ?.results
            ?.filter { it.mediaType == "movie" || it.mediaType == "tv" }
            .orEmpty()
        if (!strict) return raw
        val filtered = raw.filter { TmdbCatalogFilter.isAcceptableStrict(it) }
        if (filtered.size >= 12) return filtered
        return coroutineScope {
            val fm = async { freshMovies(strict = true) }
            val ft = async { freshSeries(strict = true) }
            TmdbCatalogFilter.mergeUnique(
                filtered,
                TmdbCatalogFilter.interleaveUnique(fm.await(), ft.await())
            )
        }
    }

    suspend fun freshMovies(strict: Boolean = true): List<TmdbItem> {
        if (!strict) return nowPlayingMovies(page = 1, strict = false)
        val movieCut = TmdbCatalogFilter.movieCutoffDate()
        val yearAgo = TmdbCatalogFilter.oneYearAgoDate()
        return coroutineScope {
            val core = async {
                get<TmdbPagedResponse>(
                    "discover/movie?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&primary_release_date.gte=$yearAgo&primary_release_date.lte=$movieCut" +
                        "&with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}" +
                        "&vote_count.gte=200&vote_average.gte=6.4" +
                        "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM}&page=1"
                )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            val global = async {
                get<TmdbPagedResponse>(
                    "discover/movie?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&primary_release_date.gte=$yearAgo&primary_release_date.lte=$movieCut" +
                        "&with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}" +
                        "&vote_count.gte=1500&vote_average.gte=7.2" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM}&page=1"
                )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            TmdbCatalogFilter.mergeUnique(core.await(), global.await())
        }
    }

    suspend fun freshSeries(strict: Boolean = true): List<TmdbItem> {
        if (!strict) return onTheAirSeries()
        val tvCut = TmdbCatalogFilter.tvCutoffDate()
        val yearAgo = TmdbCatalogFilter.oneYearAgoDate()
        return coroutineScope {
            val core = async {
                get<TmdbPagedResponse>(
                    "discover/tv?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&first_air_date.gte=$yearAgo&first_air_date.lte=$tvCut" +
                        "&vote_count.gte=100&vote_average.gte=6.8" +
                        "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}&page=1"
                )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            val global = async {
                get<TmdbPagedResponse>(
                    "discover/tv?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&first_air_date.gte=$yearAgo&first_air_date.lte=$tvCut" +
                        "&vote_count.gte=1000&vote_average.gte=7.2" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}&page=1"
                )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            TmdbCatalogFilter.mergeUnique(core.await(), global.await())
        }
    }

    suspend fun networkSeries(
        networkIds: String,
        minVotes: Int,
        minRating: Double,
        strict: Boolean = true,
        includeKorean: Boolean = false
    ): List<TmdbItem> {
        val tvCut = TmdbCatalogFilter.tvCutoffDate()
        val filterPart = if (strict) {
            val langs = if (includeKorean) "${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}|ko"
            else TmdbCatalogFilter.CORE_LANGUAGES_PARAM
            "&vote_count.gte=$minVotes&vote_average.gte=$minRating" +
                "&with_original_language=$langs" +
                "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}" +
                "&first_air_date.lte=$tvCut"
        } else ""
        val list = get<TmdbPagedResponse>(
            "discover/tv?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                "&with_networks=$networkIds$filterPart&page=1"
        )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
        return if (strict && includeKorean) {
            list.filter {
                val lang = it.originalLanguage?.lowercase().orEmpty()
                lang in TmdbCatalogFilter.CORE_LANGUAGES || (it.voteCount >= 1000 && it.voteAverage >= 7.2)
            }
        } else list
    }

    suspend fun popularMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("movie/popular?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
        }
        val movieCut = TmdbCatalogFilter.movieCutoffDate()
        return coroutineScope {
            val core = async {
                get<TmdbPagedResponse>(
                    "discover/movie?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&vote_count.gte=400&vote_average.gte=6.2" +
                        "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM}" +
                        "&with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}" +
                        "&primary_release_date.lte=$movieCut&page=$page"
                )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            val global = async {
                get<TmdbPagedResponse>(
                    "discover/movie?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&vote_count.gte=2500&vote_average.gte=7.0" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM}" +
                        "&with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}" +
                        "&primary_release_date.lte=$movieCut&page=$page"
                )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            TmdbCatalogFilter.mergeUnique(core.await(), global.await())
        }
    }

    suspend fun nowPlayingMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        if (strict) freshMovies(strict = true)
        else get<TmdbPagedResponse>("movie/now_playing?language=ru-RU&page=$page")
            ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()

    suspend fun topRatedMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("movie/top_rated?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
        }
        val movieCut = TmdbCatalogFilter.movieCutoffDate()
        return get<TmdbPagedResponse>(
            "discover/movie?language=ru-RU&include_adult=false&sort_by=vote_average.desc" +
                "&vote_count.gte=2000" +
                "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                "&without_genres=${TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM}" +
                "&primary_release_date.lte=$movieCut&page=$page"
        )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
    }

    suspend fun popularSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("tv/popular?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
        }
        val tvCut = TmdbCatalogFilter.tvCutoffDate()
        return coroutineScope {
            val core = async {
                get<TmdbPagedResponse>(
                    "discover/tv?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&vote_count.gte=200&vote_average.gte=6.5" +
                        "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}" +
                        "&first_air_date.lte=$tvCut&page=$page"
                )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            val global = async {
                get<TmdbPagedResponse>(
                    "discover/tv?language=ru-RU&include_adult=false&sort_by=popularity.desc" +
                        "&vote_count.gte=1500&vote_average.gte=7.2" +
                        "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}" +
                        "&first_air_date.lte=$tvCut&page=$page"
                )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            TmdbCatalogFilter.mergeUnique(core.await(), global.await())
        }
    }

    suspend fun onTheAirSeries(page: Int = 1): List<TmdbItem> =
        get<TmdbPagedResponse>("tv/on_the_air?language=ru-RU&page=$page")
            ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()

    suspend fun topRatedSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("tv/top_rated?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
        }
        val tvCut = TmdbCatalogFilter.tvCutoffDate()
        return get<TmdbPagedResponse>(
            "discover/tv?language=ru-RU&include_adult=false&sort_by=vote_average.desc" +
                "&vote_count.gte=800" +
                "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}" +
                "&without_genres=${TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM}" +
                "&first_air_date.lte=$tvCut&page=$page"
        )?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
    }

    suspend fun animationMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("discover/movie?language=ru-RU&with_genres=16&sort_by=popularity.desc&page=$page")
                ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
        }
        val movieCut = TmdbCatalogFilter.movieCutoffDate()
        // Allow Japanese anime classics as well as Pixar/DreamWorks
        return get<TmdbPagedResponse>(
            "discover/movie?language=ru-RU&include_adult=false&with_genres=16" +
                "&sort_by=popularity.desc&vote_count.gte=500&vote_average.gte=6.8" +
                "&with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}" +
                "&primary_release_date.lte=$movieCut&page=$page"
        )?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
    }

    suspend fun discoverByGenre(
        mediaType: String,
        genreId: Int,
        page: Int = 1,
        strict: Boolean = true
    ): List<TmdbItem> {
        if (!strict) {
            return get<TmdbPagedResponse>("discover/$mediaType?language=ru-RU&with_genres=$genreId&sort_by=popularity.desc&vote_count.gte=50&page=$page")
                ?.results?.map { it.copy(mediaType = mediaType) }.orEmpty()
        }
        val isTv = mediaType == "tv"
        val dateParam = if (isTv) "first_air_date.lte=${TmdbCatalogFilter.tvCutoffDate()}"
        else "with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}&release_date.lte=${TmdbCatalogFilter.tvCutoffDate()}&primary_release_date.lte=${TmdbCatalogFilter.movieCutoffDate()}"
        val excluded = if (isTv) TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM
        else TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM
        val minVotes = if (isTv) 120 else 250
        val langParam = if (genreId == 16) "" else "&with_original_language=${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}"
        return get<TmdbPagedResponse>(
            "discover/$mediaType?language=ru-RU&include_adult=false&with_genres=$genreId" +
                "&sort_by=popularity.desc&vote_count.gte=$minVotes&vote_average.gte=6.2" +
                "$langParam&without_genres=$excluded&$dateParam&page=$page"
        )?.results?.map { it.copy(mediaType = mediaType) }.orEmpty()
    }

    suspend fun logoPath(mediaType: String, id: Int): String? {
        val key = "$mediaType:$id"
        logoPathCache.get(key)?.let { return it.ifEmpty { null } }
        detailsCache.get(key)?.let { d ->
            val path = d.bestLogoPath
            logoPathCache.put(key, path.orEmpty())
            return path
        }
        val result = get<TmdbImages>("$mediaType/$id/images?include_image_language=ru,en,null")
        val path = result?.bestLogoPath
        if (result != null) {
            logoPathCache.put(key, path.orEmpty())
        }
        return path
    }

    suspend fun details(mediaType: String, id: Int, forceRefresh: Boolean = false): TmdbDetails? {
        val key = "$mediaType:$id"
        if (!forceRefresh) {
            detailsCache.get(key)?.let { return it }
        }
        val result = get<TmdbDetails>(
            "$mediaType/$id?language=ru-RU&append_to_response=credits,recommendations,similar,images,external_ids&include_image_language=ru,en,null"
        )
        if (result != null) {
            detailsCache.put(key, result)
        }
        return result
    }

    suspend fun seasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetails? {
        val key = "$tvId:$seasonNumber"
        seasonCache.get(key)?.let { return it }
        val result = get<TmdbSeasonDetails>("tv/$tvId/season/$seasonNumber?language=ru-RU")
        if (result != null) {
            seasonCache.put(key, result)
        }
        return result
    }

    suspend fun externalIds(mediaType: String, id: Int): String? {
        val key = "$mediaType:$id"
        detailsCache.get(key)?.externalIds?.imdbId?.takeIf { it.startsWith("tt") }?.let { return it }
        return get<TmdbExternalIds>("$mediaType/$id/external_ids")
            ?.imdbId
            ?.takeIf { it.startsWith("tt") }
    }

    suspend fun episodeExternalIds(tvId: Int, seasonNumber: Int, episodeNumber: Int): String? {
        return get<TmdbExternalIds>("tv/$tvId/season/$seasonNumber/episode/$episodeNumber/external_ids")
            ?.imdbId
            ?.takeIf { it.startsWith("tt") }
    }

    suspend fun searchMulti(query: String, page: Int = 1): List<TmdbItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")
        return get<TmdbPagedResponse>("search/multi?language=ru-RU&include_adult=false&query=$encoded&page=$page")
            ?.results
            ?.filter { it.mediaType == "movie" || it.mediaType == "tv" }
            .orEmpty()
    }

    companion object {
        // Same public TMDB API key used by Lampa in VibeXFilms
        const val API_KEY = "4ef0d7355d9ffb5151e987764708ce96"

        val MOVIE_GENRES = listOf(
            0 to "Все",
            28 to "Боевики",
            878 to "Фантастика",
            18 to "Драмы",
            35 to "Комедии",
            53 to "Триллеры",
            80 to "Криминал",
            14 to "Фэнтези",
            16 to "Анимация"
        )

        val TV_GENRES = listOf(
            0 to "Все",
            10759 to "Боевик",
            10765 to "Фантастика",
            18 to "Драмы",
            35 to "Комедии",
            9648 to "Детективы",
            80 to "Криминал",
            16 to "Анимация"
        )
    }
}
