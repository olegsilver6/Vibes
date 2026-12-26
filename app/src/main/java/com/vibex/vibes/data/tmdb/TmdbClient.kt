package com.vibex.vibes.data.tmdb

import android.util.Log
import com.vibex.vibes.data.net.SingleFlight
import com.vibex.vibes.data.net.TtlLruCache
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
    private val proxyUrlProvider: suspend () -> String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    },
    clockMs: () -> Long = System::currentTimeMillis
) {
    constructor(
        settingsRepository: SettingsRepository,
        client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build(),
        json: Json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    ) : this(
        proxyUrlProvider = { settingsRepository.current().tmdbProxyUrl },
        client = client,
        json = json
    )

    private val catalogCache = TtlLruCache<String, List<TmdbItem>>(48, 15L * 60_000L, clockMs)
    private val detailsCache = TtlLruCache<String, TmdbDetails>(60, 30L * 60_000L, clockMs)
    private val seasonCache = TtlLruCache<String, TmdbSeasonDetails>(80, 30L * 60_000L, clockMs)
    private val logoPathCache = TtlLruCache<String, String>(150, 60L * 60_000L, clockMs)
    private val externalIdCache = TtlLruCache<String, String>(300, 60L * 60_000L, clockMs)

    private val catalogFlight = SingleFlight<String, List<TmdbItem>>()
    private val detailsFlight = SingleFlight<String, TmdbDetails?>()
    private val seasonFlight = SingleFlight<String, TmdbSeasonDetails?>()
    private val logoFlight = SingleFlight<String, String?>()
    private val externalIdFlight = SingleFlight<String, String?>()

    private suspend fun apiBase(): String {
        val proxy = proxyUrlProvider()
        return if (proxy.isNotBlank()) "$proxy/https://api.themoviedb.org/3/"
        else "https://api.themoviedb.org/3/"
    }

    suspend fun imageUrl(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        val proxy = proxyUrlProvider()
        val direct = "https://image.tmdb.org/t/p/$size$path"
        return if (proxy.isNotBlank()) "$proxy/$direct" else direct
    }

    fun imageUrlSync(path: String?, size: String = "w500", proxyUrl: String = ""): String? {
        if (path.isNullOrBlank()) return null
        val direct = "https://image.tmdb.org/t/p/$size$path"
        return if (proxyUrl.isNotBlank()) "$proxyUrl/$direct" else direct
    }

    private suspend fun cachedFeed(cacheKey: String, loader: suspend () -> List<TmdbItem>): List<TmdbItem> {
        val fullKey = "${proxyUrlProvider()}|$cacheKey"
        catalogCache.get(fullKey)?.let { return it }
        return catalogFlight.execute(fullKey) {
            catalogCache.get(fullKey)?.let { return@execute it }
            val loaded = loader()
            if (loaded.isNotEmpty()) {
                catalogCache.put(fullKey, loaded)
            }
            loaded
        }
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

    private suspend fun discover(
        mediaType: String,
        sortBy: String = "popularity.desc",
        page: Int = 1,
        includeAdultParam: Boolean = true,
        withGenres: Int? = null,
        withoutGenres: String? = null,
        withOriginalLanguage: String? = null,
        withNetworks: String? = null,
        voteCountGte: Int? = null,
        voteAverageGte: Double? = null,
        primaryReleaseDateGte: String? = null,
        primaryReleaseDateLte: String? = null,
        firstAirDateGte: String? = null,
        firstAirDateLte: String? = null,
        digitalOnlyCutoff: String? = null
    ): List<TmdbItem> {
        val params = buildList {
            add("language=ru-RU")
            if (includeAdultParam) add("include_adult=false")
            add("sort_by=$sortBy")
            withGenres?.let { add("with_genres=$it") }
            withNetworks?.let { add("with_networks=$it") }
            primaryReleaseDateGte?.let { add("primary_release_date.gte=$it") }
            primaryReleaseDateLte?.let { add("primary_release_date.lte=$it") }
            firstAirDateGte?.let { add("first_air_date.gte=$it") }
            firstAirDateLte?.let { add("first_air_date.lte=$it") }
            digitalOnlyCutoff?.let {
                add("with_release_type=${TmdbCatalogFilter.DIGITAL_RELEASE_TYPES_PARAM}")
                add("release_date.lte=$it")
            }
            voteCountGte?.let { add("vote_count.gte=$it") }
            voteAverageGte?.let { add("vote_average.gte=$it") }
            withOriginalLanguage?.let { add("with_original_language=$it") }
            withoutGenres?.let { add("without_genres=$it") }
            add("page=$page")
        }
        return get<TmdbPagedResponse>("discover/$mediaType?${params.joinToString("&")}")
            ?.results
            ?.map { it.copy(mediaType = mediaType) }
            .orEmpty()
    }

    suspend fun trendingAll(strict: Boolean = true): List<TmdbItem> =
        cachedFeed("trendingAll:$strict") {
            val raw = get<TmdbPagedResponse>("trending/all/week?language=ru-RU")
                ?.results
                ?.filter { it.mediaType == "movie" || it.mediaType == "tv" }
                .orEmpty()
            if (!strict) return@cachedFeed raw
            val filtered = raw.filter { TmdbCatalogFilter.isAcceptableStrict(it) }
            if (filtered.size >= 12) return@cachedFeed filtered
            coroutineScope {
                val fm = async { freshMovies(strict = true) }
                val ft = async { freshSeries(strict = true) }
                TmdbCatalogFilter.mergeUnique(
                    filtered,
                    TmdbCatalogFilter.interleaveUnique(fm.await(), ft.await())
                )
            }
        }

    suspend fun freshMovies(strict: Boolean = true): List<TmdbItem> =
        cachedFeed("freshMovies:$strict") {
            if (!strict) return@cachedFeed nowPlayingMovies(page = 1, strict = false)
            val movieCut = TmdbCatalogFilter.movieCutoffDate()
            val digitalCut = TmdbCatalogFilter.tvCutoffDate()
            val yearAgo = TmdbCatalogFilter.oneYearAgoDate()
            coroutineScope {
                val core = async {
                    discover(
                        mediaType = "movie",
                        primaryReleaseDateGte = yearAgo,
                        primaryReleaseDateLte = movieCut,
                        digitalOnlyCutoff = digitalCut,
                        voteCountGte = 200,
                        voteAverageGte = 6.4,
                        withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM
                    )
                }
                val global = async {
                    discover(
                        mediaType = "movie",
                        primaryReleaseDateGte = yearAgo,
                        primaryReleaseDateLte = movieCut,
                        digitalOnlyCutoff = digitalCut,
                        voteCountGte = 1500,
                        voteAverageGte = 7.2,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM
                    )
                }
                TmdbCatalogFilter.mergeUnique(core.await(), global.await())
            }
        }

    suspend fun freshSeries(strict: Boolean = true): List<TmdbItem> =
        cachedFeed("freshSeries:$strict") {
            if (!strict) return@cachedFeed onTheAirSeries()
            val tvCut = TmdbCatalogFilter.tvCutoffDate()
            val yearAgo = TmdbCatalogFilter.oneYearAgoDate()
            coroutineScope {
                val core = async {
                    discover(
                        mediaType = "tv",
                        firstAirDateGte = yearAgo,
                        firstAirDateLte = tvCut,
                        voteCountGte = 100,
                        voteAverageGte = 6.8,
                        withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM
                    )
                }
                val global = async {
                    discover(
                        mediaType = "tv",
                        firstAirDateGte = yearAgo,
                        firstAirDateLte = tvCut,
                        voteCountGte = 1000,
                        voteAverageGte = 7.2,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM
                    )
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
    ): List<TmdbItem> = cachedFeed("network:$networkIds:$minVotes:$minRating:$strict:$includeKorean") {
        val list = discover(
            mediaType = "tv",
            withNetworks = networkIds,
            voteCountGte = minVotes.takeIf { strict },
            voteAverageGte = minRating.takeIf { strict },
            withOriginalLanguage = if (strict) {
                if (includeKorean) "${TmdbCatalogFilter.CORE_LANGUAGES_PARAM}|ko"
                else TmdbCatalogFilter.CORE_LANGUAGES_PARAM
            } else null,
            withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM.takeIf { strict },
            firstAirDateLte = if (strict) TmdbCatalogFilter.tvCutoffDate() else null
        )
        if (strict && includeKorean) {
            list.filter {
                val lang = it.originalLanguage?.lowercase().orEmpty()
                lang in TmdbCatalogFilter.CORE_LANGUAGES || (it.voteCount >= 1000 && it.voteAverage >= 7.2)
            }
        } else list
    }

    suspend fun popularMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("popularMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("movie/popular?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            val movieCut = TmdbCatalogFilter.movieCutoffDate()
            val digitalCut = TmdbCatalogFilter.tvCutoffDate()
            coroutineScope {
                val core = async {
                    discover(
                        mediaType = "movie",
                        page = page,
                        voteCountGte = 400,
                        voteAverageGte = 6.2,
                        withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM,
                        digitalOnlyCutoff = digitalCut,
                        primaryReleaseDateLte = movieCut
                    )
                }
                val global = async {
                    discover(
                        mediaType = "movie",
                        page = page,
                        voteCountGte = 2500,
                        voteAverageGte = 7.0,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM,
                        digitalOnlyCutoff = digitalCut,
                        primaryReleaseDateLte = movieCut
                    )
                }
                TmdbCatalogFilter.mergeUnique(core.await(), global.await())
            }
        }

    suspend fun nowPlayingMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        if (strict) freshMovies(strict = true)
        else cachedFeed("nowPlayingMovies:$page:false") {
            get<TmdbPagedResponse>("movie/now_playing?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
        }

    suspend fun topRatedMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("topRatedMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("movie/top_rated?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            discover(
                mediaType = "movie",
                sortBy = "vote_average.desc",
                page = page,
                voteCountGte = 2000,
                withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                withoutGenres = TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM,
                primaryReleaseDateLte = TmdbCatalogFilter.movieCutoffDate()
            )
        }

    suspend fun popularSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("popularSeries:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("tv/popular?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            val tvCut = TmdbCatalogFilter.tvCutoffDate()
            coroutineScope {
                val core = async {
                    discover(
                        mediaType = "tv",
                        page = page,
                        voteCountGte = 200,
                        voteAverageGte = 6.5,
                        withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM,
                        firstAirDateLte = tvCut
                    )
                }
                val global = async {
                    discover(
                        mediaType = "tv",
                        page = page,
                        voteCountGte = 1500,
                        voteAverageGte = 7.2,
                        withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM,
                        firstAirDateLte = tvCut
                    )
                }
                TmdbCatalogFilter.mergeUnique(core.await(), global.await())
            }
        }

    suspend fun onTheAirSeries(page: Int = 1): List<TmdbItem> =
        cachedFeed("onTheAirSeries:$page") {
            get<TmdbPagedResponse>("tv/on_the_air?language=ru-RU&page=$page")
                ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
        }

    suspend fun topRatedSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("topRatedSeries:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("tv/top_rated?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            discover(
                mediaType = "tv",
                sortBy = "vote_average.desc",
                page = page,
                voteCountGte = 800,
                withOriginalLanguage = TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
                withoutGenres = TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM,
                firstAirDateLte = TmdbCatalogFilter.tvCutoffDate()
            )
        }

    suspend fun animationMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animationMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed discover(
                    mediaType = "movie",
                    page = page,
                    includeAdultParam = false,
                    withGenres = 16
                )
            }
            // Allow Japanese anime classics as well as Pixar/DreamWorks
            discover(
                mediaType = "movie",
                page = page,
                withGenres = 16,
                voteCountGte = 500,
                voteAverageGte = 6.8,
                digitalOnlyCutoff = TmdbCatalogFilter.tvCutoffDate(),
                primaryReleaseDateLte = TmdbCatalogFilter.movieCutoffDate()
            )
        }

    suspend fun discoverByGenre(
        mediaType: String,
        genreId: Int,
        page: Int = 1,
        strict: Boolean = true
    ): List<TmdbItem> = cachedFeed("genre:$mediaType:$genreId:$page:$strict") {
        if (!strict) {
            return@cachedFeed discover(
                mediaType = mediaType,
                page = page,
                includeAdultParam = false,
                withGenres = genreId,
                voteCountGte = 50
            )
        }
        val isTv = mediaType == "tv"
        discover(
            mediaType = mediaType,
            page = page,
            withGenres = genreId,
            voteCountGte = if (isTv) 120 else 250,
            voteAverageGte = 6.2,
            withOriginalLanguage = if (genreId == 16) null else TmdbCatalogFilter.CORE_LANGUAGES_PARAM,
            withoutGenres = if (isTv) TmdbCatalogFilter.EXCLUDED_TV_GENRES_PARAM
            else TmdbCatalogFilter.EXCLUDED_MOVIE_GENRES_PARAM,
            firstAirDateLte = if (isTv) TmdbCatalogFilter.tvCutoffDate() else null,
            primaryReleaseDateLte = if (isTv) null else TmdbCatalogFilter.movieCutoffDate(),
            digitalOnlyCutoff = if (isTv) null else TmdbCatalogFilter.tvCutoffDate()
        )
    }

    fun cachedLogoPath(mediaType: String, id: Int): String? {
        val key = "$mediaType:$id"
        logoPathCache.get(key)?.let { return it.ifEmpty { null } }
        return detailsCache.get(key)?.bestLogoPath
    }

    suspend fun logoPath(mediaType: String, id: Int): String? {
        val key = "$mediaType:$id"
        logoPathCache.get(key)?.let { return it.ifEmpty { null } }
        detailsCache.get(key)?.let { d ->
            val path = d.bestLogoPath
            logoPathCache.put(key, path.orEmpty())
            return path
        }
        return logoFlight.execute(key) {
            logoPathCache.get(key)?.let { return@execute it.ifEmpty { null } }
            val result = get<TmdbImages>("$mediaType/$id/images?include_image_language=ru,en,null")
            val path = result?.bestLogoPath
            if (result != null) {
                logoPathCache.put(key, path.orEmpty())
            }
            path
        }
    }

    suspend fun details(mediaType: String, id: Int, forceRefresh: Boolean = false): TmdbDetails? {
        val key = "$mediaType:$id"
        if (!forceRefresh) {
            detailsCache.get(key)?.let { return it }
            return detailsFlight.execute(key) {
                detailsCache.get(key)?.let { return@execute it }
                fetchAndCacheDetails(key, mediaType, id)
            }
        }
        return fetchAndCacheDetails(key, mediaType, id)
    }

    private suspend fun fetchAndCacheDetails(key: String, mediaType: String, id: Int): TmdbDetails? {
        val result = get<TmdbDetails>(
            "$mediaType/$id?language=ru-RU&append_to_response=credits,recommendations,similar,images,external_ids&include_image_language=ru,en,null"
        )
        if (result != null) {
            detailsCache.put(key, result)
            logoPathCache.put(key, result.bestLogoPath.orEmpty())
            result.externalIds?.imdbId?.takeIf { it.startsWith("tt") }?.let {
                externalIdCache.put(key, it)
            }
        }
        return result
    }

    suspend fun seasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetails? {
        val key = "$tvId:$seasonNumber"
        seasonCache.get(key)?.let { return it }
        return seasonFlight.execute(key) {
            seasonCache.get(key)?.let { return@execute it }
            val result = get<TmdbSeasonDetails>("tv/$tvId/season/$seasonNumber?language=ru-RU")
            if (result != null) {
                seasonCache.put(key, result)
            }
            result
        }
    }

    suspend fun externalIds(mediaType: String, id: Int): String? {
        val key = "$mediaType:$id"
        externalIdCache.get(key)?.let { return it.ifEmpty { null } }
        detailsCache.get(key)?.externalIds?.imdbId?.takeIf { it.startsWith("tt") }?.let {
            externalIdCache.put(key, it)
            return it
        }
        return externalIdFlight.execute(key) {
            externalIdCache.get(key)?.let { return@execute it.ifEmpty { null } }
            val imdbId = get<TmdbExternalIds>("$mediaType/$id/external_ids")
                ?.imdbId
                ?.takeIf { it.startsWith("tt") }
            if (imdbId != null) {
                externalIdCache.put(key, imdbId)
            }
            imdbId
        }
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
