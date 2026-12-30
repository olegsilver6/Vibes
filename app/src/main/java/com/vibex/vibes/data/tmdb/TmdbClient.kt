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

    private val catalogCache = TtlLruCache<String, List<TmdbItem>>(128, CATALOG_CACHE_TTL_MS, clockMs)
    private val detailsCache = TtlLruCache<String, TmdbDetails>(60, METADATA_CACHE_TTL_MS, clockMs)
    private val tvAirStatusCache = TtlLruCache<Int, TmdbTvAirStatus>(80, TV_AIR_STATUS_CACHE_TTL_MS, clockMs)
    private val seasonCache = TtlLruCache<String, TmdbSeasonDetails>(80, METADATA_CACHE_TTL_MS, clockMs)
    private val logoPathCache = TtlLruCache<String, String>(150, METADATA_CACHE_TTL_MS, clockMs)
    private val externalIdCache = TtlLruCache<String, String>(300, METADATA_CACHE_TTL_MS, clockMs)

    private val catalogFlight = SingleFlight<String, List<TmdbItem>>()
    private val detailsFlight = SingleFlight<String, TmdbDetails?>()
    private val tvAirStatusFlight = SingleFlight<Int, TmdbTvAirStatus?>()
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
        withGenresParam: String? = null,
        withoutGenres: String? = null,
        withOriginalLanguage: String? = null,
        withNetworks: String? = null,
        withKeywords: String? = null,
        certificationCountry: String? = null,
        certificationLte: String? = null,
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
            (withGenresParam ?: withGenres?.toString())?.let { add("with_genres=$it") }
            withNetworks?.let { add("with_networks=$it") }
            withKeywords?.let { add("with_keywords=$it") }
            if (mediaType == "movie" && !certificationCountry.isNullOrBlank() && !certificationLte.isNullOrBlank()) {
                add("certification_country=$certificationCountry")
                add("certification.lte=$certificationLte")
            }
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

    private suspend fun discoverByRule(
        mediaType: String,
        rule: CatalogFilterConfig.DiscoverRule,
        sortBy: String = "popularity.desc",
        page: Int = 1,
        withGenres: Int? = null,
        withGenresParam: String? = null,
        withNetworks: String? = null,
        withKeywords: String? = null
    ): List<TmdbItem> {
        val isTv = mediaType == "tv"
        val lookback = rule.lookbackDays?.let { TmdbCatalogFilter.daysAgoDate(it) }
        val movieCut = if (!isTv && rule.useMovieReleaseLag) TmdbCatalogFilter.movieCutoffDate() else null
        val tvCut = if (isTv && rule.useTvAirDateCutoff) TmdbCatalogFilter.tvCutoffDate() else null
        val digitalCut = if (!isTv && rule.digitalOnly) TmdbCatalogFilter.tvCutoffDate() else null
        return discover(
            mediaType = mediaType,
            sortBy = sortBy,
            page = page,
            withGenres = withGenres,
            withGenresParam = withGenresParam,
            withoutGenres = rule.excludedGenresParam,
            withOriginalLanguage = rule.originalLanguageParam,
            withNetworks = withNetworks,
            withKeywords = withKeywords ?: rule.withKeywordsParam,
            certificationCountry = rule.certificationCountry,
            certificationLte = rule.certificationLte,
            voteCountGte = rule.minVotes,
            voteAverageGte = rule.minRating,
            primaryReleaseDateGte = if (!isTv) lookback else null,
            primaryReleaseDateLte = movieCut,
            firstAirDateGte = if (isTv) lookback else null,
            firstAirDateLte = tvCut,
            digitalOnlyCutoff = digitalCut
        )
    }

    suspend fun trendingAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("trendingAll:$page:$strict") {
            val raw = get<TmdbPagedResponse>("trending/all/week?language=ru-RU&page=$page")
                ?.results
                ?.filter { it.mediaType == "movie" || it.mediaType == "tv" }
                .orEmpty()
            if (!strict) return@cachedFeed raw
            val filtered = raw.filter { TmdbCatalogFilter.isAcceptableStrict(it) }
            if (filtered.size >= CatalogFilterConfig.TRENDING.minFallbackCount || page > 1) {
                return@cachedFeed filtered
            }
            coroutineScope {
                val fm = async { freshMovies(page = 1, strict = true) }
                val ft = async { freshSeries(page = 1, strict = true) }
                TmdbCatalogFilter.mergeUnique(
                    filtered,
                    TmdbCatalogFilter.interleaveUnique(fm.await(), ft.await())
                )
            }
        }

    suspend fun freshMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("freshMovies:$page:$strict") {
            if (!strict) return@cachedFeed nowPlayingMovies(page = page, strict = false)
            discoverByRule("movie", CatalogFilterConfig.FRESH_MOVIES, page = page)
        }

    suspend fun freshSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("freshSeries:$page:$strict") {
            if (!strict) return@cachedFeed onTheAirSeries(page = page)
            discoverByRule("tv", CatalogFilterConfig.FRESH_SERIES, page = page)
        }

    suspend fun freshAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("freshAll:$page:$strict") {
            coroutineScope {
                val movies = async { freshMovies(page = page, strict = strict) }
                val series = async { freshSeries(page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun networkSeries(
        rule: CatalogFilterConfig.NetworkStrictRule,
        page: Int = 1,
        strict: Boolean = true
    ): List<TmdbItem> = networkSeries(
        networkIds = rule.networkIds,
        minVotes = rule.minVotes,
        minRating = rule.minRating,
        strict = strict,
        includeKorean = rule.includeKorean,
        page = page,
        koreanPostMinVotes = rule.koreanPostMinVotes,
        koreanPostMinRating = rule.koreanPostMinRating
    )

    suspend fun networkSeries(
        networkIds: String,
        minVotes: Int,
        minRating: Double,
        strict: Boolean = true,
        includeKorean: Boolean = false,
        page: Int = 1,
        koreanPostMinVotes: Int = CatalogFilterConfig.NETWORK_NETFLIX_RULE.koreanPostMinVotes,
        koreanPostMinRating: Double = CatalogFilterConfig.NETWORK_NETFLIX_RULE.koreanPostMinRating
    ): List<TmdbItem> = cachedFeed(
        "network:$networkIds:$minVotes:$minRating:$strict:$includeKorean:$page:$koreanPostMinVotes:$koreanPostMinRating"
    ) {
        val list = discover(
            mediaType = "tv",
            page = page,
            withNetworks = networkIds,
            voteCountGte = minVotes.takeIf { strict },
            voteAverageGte = minRating.takeIf { strict },
            withOriginalLanguage = if (strict) {
                if (includeKorean) "${CatalogFilterConfig.CORE_LANGUAGES_PARAM}|ko"
                else CatalogFilterConfig.CORE_LANGUAGES_PARAM
            } else null,
            withoutGenres = CatalogFilterConfig.EXCLUDED_TV_GENRES_PARAM.takeIf { strict },
            firstAirDateLte = if (strict) TmdbCatalogFilter.tvCutoffDate() else null
        )
        if (strict && includeKorean) {
            list.filter {
                val lang = it.originalLanguage?.lowercase().orEmpty()
                lang in CatalogFilterConfig.CORE_LANGUAGES ||
                    (it.voteCount >= koreanPostMinVotes && it.voteAverage >= koreanPostMinRating)
            }
        } else list
    }

    suspend fun popularMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("popularMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("movie/popular?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "movie") }.orEmpty()
            }
            discoverByRule("movie", CatalogFilterConfig.POPULAR_MOVIES, page = page)
        }

    suspend fun nowPlayingMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        if (strict) freshMovies(page = page, strict = true)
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
            discoverByRule(
                mediaType = "movie",
                rule = CatalogFilterConfig.TOP_RATED_MOVIES,
                sortBy = "vote_average.desc",
                page = page
            )
        }

    suspend fun popularSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("popularSeries:$page:$strict") {
            if (!strict) {
                return@cachedFeed get<TmdbPagedResponse>("tv/popular?language=ru-RU&page=$page")
                    ?.results?.map { it.copy(mediaType = "tv") }.orEmpty()
            }
            discoverByRule("tv", CatalogFilterConfig.POPULAR_SERIES, page = page)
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
            discoverByRule(
                mediaType = "tv",
                rule = CatalogFilterConfig.TOP_RATED_SERIES,
                sortBy = "vote_average.desc",
                page = page
            )
        }

    suspend fun animationMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animationMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed discover(
                    mediaType = "movie",
                    page = page,
                    includeAdultParam = false,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
            // Allow Japanese anime classics as well as Pixar/DreamWorks
            discoverByRule(
                mediaType = "movie",
                rule = CatalogFilterConfig.ANIMATION_MOVIES,
                page = page,
                withGenres = CatalogFilterConfig.GENRE_ANIMATION
            )
        }

    suspend fun animationSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animationSeries:$page:$strict") {
            if (!strict) {
                return@cachedFeed discover(
                    mediaType = "tv",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
            discoverByRule(
                mediaType = "tv",
                rule = CatalogFilterConfig.ANIMATION_SERIES,
                page = page,
                withGenres = CatalogFilterConfig.GENRE_ANIMATION
            )
        }

    suspend fun animationAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animationAll:$page:$strict") {
            coroutineScope {
                val movies = async { animationMovies(page = page, strict = strict) }
                val series = async { animationSeries(page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun documentaryMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("documentaryMovies:$page:$strict") {
            if (!strict) {
                return@cachedFeed discover(
                    mediaType = "movie",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                )
            }
            discoverByRule(
                mediaType = "movie",
                rule = CatalogFilterConfig.DOCUMENTARY_MOVIES,
                page = page,
                withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
            )
        }

    suspend fun documentarySeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("documentarySeries:$page:$strict") {
            if (!strict) {
                return@cachedFeed discover(
                    mediaType = "tv",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                )
            }
            discoverByRule(
                mediaType = "tv",
                rule = CatalogFilterConfig.DOCUMENTARY_SERIES,
                page = page,
                withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
            )
        }

    suspend fun documentaryAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("documentaryAll:$page:$strict") {
            coroutineScope {
                val movies = async { documentaryMovies(page = page, strict = strict) }
                val series = async { documentarySeries(page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    // --- Раздел «Документальное» ---

    private data class TopicQuery(
        val genresParam: String,
        val keywordsParam: String? = null
    )

    private fun documentaryTopicQuery(mediaType: String, topicId: Int): TopicQuery? = when (topicId) {
        1 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_NATURE)
        2 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_SPACE)
        3 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_SCIENCE)
        4 -> if (mediaType == "movie") {
            TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY},${CatalogFilterConfig.GENRE_HISTORY}")
        } else {
            TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_HISTORY_TV)
        }
        5 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY},${CatalogFilterConfig.GENRE_CRIME}")
        6 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_BIO_MUSIC)
        7 -> TopicQuery("${CatalogFilterConfig.GENRE_DOCUMENTARY}", CatalogFilterConfig.KEYWORDS_DOC_TRAVEL_SPORT)
        else -> null
    }

    suspend fun documentaryFreshAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("docFreshAll:$page:$strict") {
            coroutineScope {
                val movies = async {
                    if (!strict) {
                        discover(
                            mediaType = "movie",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY,
                            primaryReleaseDateGte = TmdbCatalogFilter.oneYearAgoDate()
                        )
                    } else {
                        discoverByRule(
                            mediaType = "movie",
                            rule = CatalogFilterConfig.DOCUMENTARY_FRESH_MOVIES,
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    }
                }
                val series = async {
                    if (!strict) {
                        discover(
                            mediaType = "tv",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY,
                            firstAirDateGte = TmdbCatalogFilter.oneYearAgoDate()
                        )
                    } else {
                        discoverByRule(
                            mediaType = "tv",
                            rule = CatalogFilterConfig.DOCUMENTARY_FRESH_SERIES,
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    }
                }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun documentaryTopAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("docTopAll:$page:$strict") {
            coroutineScope {
                val movies = async {
                    if (!strict) {
                        discover(
                            mediaType = "movie",
                            sortBy = "vote_average.desc",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    } else {
                        discoverByRule(
                            mediaType = "movie",
                            rule = CatalogFilterConfig.DOCUMENTARY_TOP_MOVIES,
                            sortBy = "vote_average.desc",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    }
                }
                val series = async {
                    if (!strict) {
                        discover(
                            mediaType = "tv",
                            sortBy = "vote_average.desc",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    } else {
                        discoverByRule(
                            mediaType = "tv",
                            rule = CatalogFilterConfig.DOCUMENTARY_TOP_SERIES,
                            sortBy = "vote_average.desc",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_DOCUMENTARY
                        )
                    }
                }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun documentaryTopicMovies(topicId: Int, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("docTopicMovie:$topicId:$page:$strict") {
            val q = documentaryTopicQuery("movie", topicId) ?: return@cachedFeed emptyList()
            if (!strict) {
                discover(
                    mediaType = "movie",
                    page = page,
                    withGenresParam = q.genresParam,
                    withKeywords = q.keywordsParam
                )
            } else {
                discoverByRule(
                    mediaType = "movie",
                    rule = CatalogFilterConfig.DOCUMENTARY_TOPIC_MOVIES,
                    page = page,
                    withGenresParam = q.genresParam,
                    withKeywords = q.keywordsParam
                )
            }
        }

    suspend fun documentaryTopicSeries(topicId: Int, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("docTopicTv:$topicId:$page:$strict") {
            val q = documentaryTopicQuery("tv", topicId) ?: return@cachedFeed emptyList()
            if (!strict) {
                discover(
                    mediaType = "tv",
                    page = page,
                    withGenresParam = q.genresParam,
                    withKeywords = q.keywordsParam
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.DOCUMENTARY_TOPIC_SERIES,
                    page = page,
                    withGenresParam = q.genresParam,
                    withKeywords = q.keywordsParam
                )
            }
        }

    suspend fun documentaryTopicAll(topicId: Int, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("docTopicAll:$topicId:$page:$strict") {
            coroutineScope {
                val movies = async { documentaryTopicMovies(topicId, page = page, strict = strict) }
                val series = async { documentaryTopicSeries(topicId, page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    // --- Раздел «Анимация» ---

    private fun animationTopicGenres(mediaType: String, topicId: Int): String? = when (topicId) {
        5 -> "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_FAMILY}"
        6 -> if (mediaType == "movie") {
            "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_SCIFI_MOVIE}"
        } else {
            "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_TV_SCIFI_FANTASY}"
        }
        7 -> "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_COMEDY}"
        8 -> if (mediaType == "movie") {
            "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_ACTION_MOVIE}"
        } else {
            "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_TV_ACTION_ADVENTURE}"
        }
        else -> null
    }

    suspend fun animationFreshAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animFreshAll:$page:$strict") {
            coroutineScope {
                val movies = async {
                    if (!strict) {
                        discover(
                            mediaType = "movie",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_ANIMATION,
                            primaryReleaseDateGte = TmdbCatalogFilter.oneYearAgoDate()
                        )
                    } else {
                        discoverByRule(
                            mediaType = "movie",
                            rule = CatalogFilterConfig.ANIMATION_FRESH_MOVIES,
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_ANIMATION
                        )
                    }
                }
                val series = async {
                    if (!strict) {
                        discover(
                            mediaType = "tv",
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_ANIMATION,
                            firstAirDateGte = TmdbCatalogFilter.oneYearAgoDate()
                        )
                    } else {
                        discoverByRule(
                            mediaType = "tv",
                            rule = CatalogFilterConfig.ANIMATION_FRESH_SERIES,
                            page = page,
                            withGenres = CatalogFilterConfig.GENRE_ANIMATION
                        )
                    }
                }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun animationTopMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animTopMovies:$page:$strict") {
            if (!strict) {
                discover(
                    mediaType = "movie",
                    sortBy = "vote_average.desc",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            } else {
                discoverByRule(
                    mediaType = "movie",
                    rule = CatalogFilterConfig.ANIMATION_TOP_MOVIES,
                    sortBy = "vote_average.desc",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
        }

    suspend fun animationTopSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animTopSeries:$page:$strict") {
            if (!strict) {
                discover(
                    mediaType = "tv",
                    sortBy = "vote_average.desc",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.ANIMATION_TOP_SERIES,
                    sortBy = "vote_average.desc",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
        }

    suspend fun animationTopAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animTopAll:$page:$strict") {
            coroutineScope {
                val movies = async { animationTopMovies(page = page, strict = strict) }
                val series = async { animationTopSeries(page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun animationAnimeMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animAnimeMovies:$page:$strict") {
            if (!strict) {
                discover(
                    mediaType = "movie",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION,
                    withOriginalLanguage = CatalogFilterConfig.LANG_JAPANESE
                )
            } else {
                discoverByRule(
                    mediaType = "movie",
                    rule = CatalogFilterConfig.ANIMATION_ANIME_MOVIES,
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
        }

    suspend fun animationAnimeSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animAnimeSeries:$page:$strict") {
            if (!strict) {
                discover(
                    mediaType = "tv",
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION,
                    withOriginalLanguage = CatalogFilterConfig.LANG_JAPANESE
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.ANIMATION_ANIME_SERIES,
                    page = page,
                    withGenres = CatalogFilterConfig.GENRE_ANIMATION
                )
            }
        }

    suspend fun animationKidsMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animKidsMovies:$page:$strict") {
            val genres = "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_FAMILY}"
            if (!strict) {
                discover(
                    mediaType = "movie",
                    page = page,
                    withGenresParam = genres,
                    certificationCountry = "US",
                    certificationLte = "G"
                )
            } else {
                discoverByRule(
                    mediaType = "movie",
                    rule = CatalogFilterConfig.ANIMATION_KIDS_MOVIES,
                    page = page,
                    withGenresParam = genres
                )
            }
        }

    suspend fun animationKidsSeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animKidsSeries:$page:$strict") {
            val genres = "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_TV_KIDS}"
            if (!strict) {
                discover(
                    mediaType = "tv",
                    page = page,
                    withGenresParam = genres
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.ANIMATION_KIDS_SERIES,
                    page = page,
                    withGenresParam = genres
                )
            }
        }

    suspend fun animationKidsAll(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animKidsAll:$page:$strict") {
            coroutineScope {
                val movies = async { animationKidsMovies(page = page, strict = strict) }
                val series = async { animationKidsSeries(page = page, strict = strict) }
                TmdbCatalogFilter.interleaveUnique(movies.await(), series.await())
            }
        }

    suspend fun animationComedySeries(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animComedySeries:$page:$strict") {
            val genres = "${CatalogFilterConfig.GENRE_ANIMATION},${CatalogFilterConfig.GENRE_COMEDY}"
            if (!strict) {
                discover(
                    mediaType = "tv",
                    page = page,
                    withGenresParam = genres
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.ANIMATION_COMEDY_SERIES,
                    page = page,
                    withGenresParam = genres
                )
            }
        }

    suspend fun animationFamilyMovies(page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        animationTopicMovies(topicId = 5, page = page, strict = strict)

    suspend fun animationTopicMovies(topicId: Int, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animTopicMovie:$topicId:$page:$strict") {
            val genres = animationTopicGenres("movie", topicId) ?: return@cachedFeed emptyList()
            if (!strict) {
                discover(
                    mediaType = "movie",
                    page = page,
                    withGenresParam = genres
                )
            } else {
                discoverByRule(
                    mediaType = "movie",
                    rule = CatalogFilterConfig.ANIMATION_TOPIC_MOVIES,
                    page = page,
                    withGenresParam = genres
                )
            }
        }

    suspend fun animationTopicSeries(topicId: Int, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        cachedFeed("animTopicTv:$topicId:$page:$strict") {
            if (topicId == 7) {
                return@cachedFeed animationComedySeries(page = page, strict = strict)
            }
            val genres = animationTopicGenres("tv", topicId) ?: return@cachedFeed emptyList()
            if (!strict) {
                discover(
                    mediaType = "tv",
                    page = page,
                    withGenresParam = genres
                )
            } else {
                discoverByRule(
                    mediaType = "tv",
                    rule = CatalogFilterConfig.ANIMATION_TOPIC_SERIES,
                    page = page,
                    withGenresParam = genres
                )
            }
        }

    suspend fun discoverByGenre(
        mediaType: String,
        genreId: Int,
        page: Int = 1,
        strict: Boolean = true
    ): List<TmdbItem> = cachedFeed("genre:$mediaType:$genreId:$page:$strict") {
        val isAnimation = genreId == CatalogFilterConfig.GENRE_ANIMATION
        if (!strict) {
            return@cachedFeed discover(
                mediaType = mediaType,
                page = page,
                includeAdultParam = false,
                withGenres = genreId,
                withoutGenres = if (isAnimation) null else CatalogFilterConfig.GENRE_ANIMATION.toString(),
                voteCountGte = CatalogFilterConfig.GENRE_ALL_MODE_MIN_VOTES
            )
        }
        val baseRule = if (mediaType == "tv") CatalogFilterConfig.GENRE_TV else CatalogFilterConfig.GENRE_MOVIE
        val rule = if (isAnimation) {
            baseRule.copy(
                originalLanguageParam = null,
                excludedGenresParam = if (mediaType == "tv") {
                    CatalogFilterConfig.EXCLUDED_ANIMATION_TV_GENRES_PARAM
                } else {
                    CatalogFilterConfig.EXCLUDED_MOVIE_GENRES_PARAM
                }
            )
        } else {
            baseRule
        }
        discoverByRule(
            mediaType = mediaType,
            rule = rule,
            page = page,
            withGenres = genreId
        )
    }

    suspend fun fetchCatalogFeed(feedKey: String, page: Int = 1, strict: Boolean = true): List<TmdbItem> =
        when {
            feedKey == CatalogFeeds.TRENDING -> trendingAll(page = page, strict = strict)
            feedKey == CatalogFeeds.FRESH_ALL -> freshAll(page = page, strict = strict)
            feedKey == CatalogFeeds.FRESH_MOVIES -> freshMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.FRESH_SERIES -> freshSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.NETWORK_HBO -> networkSeries(CatalogFilterConfig.NETWORK_HBO, page = page, strict = strict)
            feedKey == CatalogFeeds.NETWORK_APPLE -> networkSeries(CatalogFilterConfig.NETWORK_APPLE, page = page, strict = strict)
            feedKey == CatalogFeeds.NETWORK_NETFLIX -> networkSeries(CatalogFilterConfig.NETWORK_NETFLIX_RULE, page = page, strict = strict)
            feedKey == CatalogFeeds.POPULAR_MOVIES -> popularMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.POPULAR_SERIES -> popularSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.TOP_MOVIES -> topRatedMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.TOP_SERIES -> topRatedSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIMATION_ALL -> animationAll(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIMATION_MOVIES -> animationMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.DOCUMENTARY_ALL -> documentaryAll(page = page, strict = strict)
            feedKey == CatalogFeeds.DOC_FRESH_ALL -> documentaryFreshAll(page = page, strict = strict)
            feedKey == CatalogFeeds.DOC_TOP_ALL -> documentaryTopAll(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_FRESH_ALL -> animationFreshAll(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_SERIES -> animationSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_TOP_ALL -> animationTopAll(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_TOP_MOVIES -> animationTopMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_TOP_SERIES -> animationTopSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_ANIME_MOVIES -> animationAnimeMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_ANIME_SERIES -> animationAnimeSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_KIDS_ALL -> animationKidsAll(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_KIDS_MOVIES -> animationKidsMovies(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_KIDS_SERIES -> animationKidsSeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_COMEDY_SERIES -> animationComedySeries(page = page, strict = strict)
            feedKey == CatalogFeeds.ANIM_FAMILY_MOVIES -> animationFamilyMovies(page = page, strict = strict)
            feedKey.startsWith("doc_topic_all:") -> {
                val topicId = feedKey.substringAfter("doc_topic_all:").toIntOrNull() ?: return emptyList()
                documentaryTopicAll(topicId, page = page, strict = strict)
            }
            feedKey.startsWith("doc_topic_movie:") -> {
                val topicId = feedKey.substringAfter("doc_topic_movie:").toIntOrNull() ?: return emptyList()
                documentaryTopicMovies(topicId, page = page, strict = strict)
            }
            feedKey.startsWith("doc_topic_tv:") -> {
                val topicId = feedKey.substringAfter("doc_topic_tv:").toIntOrNull() ?: return emptyList()
                documentaryTopicSeries(topicId, page = page, strict = strict)
            }
            feedKey.startsWith("anim_topic_movie:") -> {
                val topicId = feedKey.substringAfter("anim_topic_movie:").toIntOrNull() ?: return emptyList()
                animationTopicMovies(topicId, page = page, strict = strict)
            }
            feedKey.startsWith("anim_topic_tv:") -> {
                val topicId = feedKey.substringAfter("anim_topic_tv:").toIntOrNull() ?: return emptyList()
                animationTopicSeries(topicId, page = page, strict = strict)
            }
            feedKey.startsWith("genre_movie:") -> {
                val genreId = feedKey.substringAfter("genre_movie:").toIntOrNull() ?: return emptyList()
                discoverByGenre("movie", genreId, page = page, strict = strict)
            }
            feedKey.startsWith("genre_tv:") -> {
                val genreId = feedKey.substringAfter("genre_tv:").toIntOrNull() ?: return emptyList()
                discoverByGenre("tv", genreId, page = page, strict = strict)
            }
            else -> emptyList()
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

    fun cachedTvAirStatus(tvId: Int): TmdbTvAirStatus? =
        tvAirStatusCache.get(tvId) ?: detailsCache.get("tv:$tvId")?.toTvAirStatus()

    suspend fun tvAirStatus(tvId: Int): TmdbTvAirStatus? {
        cachedTvAirStatus(tvId)?.let { return it }
        return tvAirStatusFlight.execute(tvId) {
            cachedTvAirStatus(tvId)?.let { return@execute it }
            val result = get<TmdbTvAirStatus>("tv/$tvId?language=ru-RU")
            if (result != null) {
                tvAirStatusCache.put(tvId, result)
            }
            result
        }
    }

    private suspend fun fetchAndCacheDetails(key: String, mediaType: String, id: Int): TmdbDetails? {
        val result = get<TmdbDetails>(
            "$mediaType/$id?language=ru-RU&append_to_response=credits,recommendations,similar,images,external_ids&include_image_language=ru,en,null"
        )
        if (result != null) {
            detailsCache.put(key, result)
            if (mediaType == "tv") {
                tvAirStatusCache.put(id, result.toTvAirStatus())
            }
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
        const val API_KEY = "4ef0d7355d9ffb5151e987764708ce96"

        internal const val CATALOG_CACHE_TTL_MS = 3L * 60L * 60_000L
        internal const val TV_AIR_STATUS_CACHE_TTL_MS = 2L * 60L * 60_000L
        internal const val METADATA_CACHE_TTL_MS = 24L * 60L * 60_000L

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
