package com.vibex.vibes.data.tmdb

/**
 * Единая точка конфигурации всех жёстких фильтров каталога TMDB (режим «Строгий»).
 * Все пороги голосов, рейтингов, языков, жанров и отсечек по датам собраны здесь,
 * чтобы их было удобно просматривать и настраивать в одном месте.
 */
object CatalogFilterConfig {
    /** Базовые языки оригинала для фильтрации (западные + русский). */
    val CORE_LANGUAGES: Set<String> = linkedSetOf("en", "ru", "fr", "de", "es", "it", "sv", "no", "da")
    val CORE_LANGUAGES_PARAM: String = CORE_LANGUAGES.joinToString("|")

    /** Исключённые жанры для обычных полок фильмов: 99 (документальные), 10770 (ТВ-фильмы). */
    val EXCLUDED_MOVIE_GENRES: Set<Int> = linkedSetOf(99, 10770)
    val EXCLUDED_MOVIE_GENRES_PARAM: String = EXCLUDED_MOVIE_GENRES.joinToString(",")

    /** Исключённые жанры для не-анимационных жанровых чипов/подборок (исключаем 16 Анимация). */
    const val EXCLUDED_MOVIE_GENRES_NO_ANIMATION_PARAM: String = "99,10770,16"
    const val EXCLUDED_TV_GENRES_NO_ANIMATION_PARAM: String = "99,10762,10763,10764,10766,10767,16"

    /** Исключённые жанры для обычных полок сериалов: 99 (докум.), 10762 (детские), 10763 (новости), 10764 (реалити), 10766 (мыльные), 10767 (ток-шоу). */
    val EXCLUDED_TV_GENRES: Set<Int> = linkedSetOf(99, 10762, 10763, 10764, 10766, 10767)
    val EXCLUDED_TV_GENRES_PARAM: String = EXCLUDED_TV_GENRES.joinToString(",")

    /** Для документальных фильмов — не исключаем жанр 99. */
    const val EXCLUDED_DOC_MOVIE_GENRES_PARAM: String = "10770"

    /** Для документальных сериалов — не исключаем жанр 99. */
    const val EXCLUDED_DOC_TV_GENRES_PARAM: String = "10762,10763,10764,10766,10767"

    /** Для мультсериалов — исключаем новости/реалити/мыльные/ток-шоу, но оставляем детские/аниме/анимацию. */
    const val EXCLUDED_ANIMATION_TV_GENRES_PARAM: String = "10763,10764,10766,10767"

    /** Отсечка по дате выхода фильма (дней назад). Используется для `trendingAll`, где TMDB не поддерживает `with_release_type`. */
    const val MOVIE_RELEASE_LAG_DAYS: Long = 21L

    /** Окно «Свежих новинок» (дней назад от текущей даты). */
    const val FRESH_LOOKBACK_DAYS: Long = 365L

    /** Типы релизов TMDB для цифровых и физических изданий: 4 (Digital), 5 (Physical). */
    const val DIGITAL_RELEASE_TYPES_PARAM: String = "4|5"

    /** Количество элементов на одну страницу выдачи после объединения/чередования. */
    const val PAGE_ITEM_LIMIT: Int = 20

    /** Идентификаторы сетей и ключевых жанров TMDB. */
    const val NETWORK_HBO_MAX: String = "49|3186"
    const val NETWORK_APPLE_TV: String = "2552"
    const val NETWORK_NETFLIX: String = "213"
    const val GENRE_ANIMATION: Int = 16
    const val GENRE_DOCUMENTARY: Int = 99
    const val GENRE_HISTORY: Int = 36
    const val GENRE_CRIME: Int = 80
    const val GENRE_FAMILY: Int = 10751
    const val GENRE_COMEDY: Int = 35
    const val GENRE_SCIFI_MOVIE: Int = 878
    const val GENRE_FANTASY_MOVIE: Int = 14
    const val GENRE_ACTION_MOVIE: Int = 28
    const val GENRE_ADVENTURE_MOVIE: Int = 12
    const val GENRE_TV_KIDS: Int = 10762
    const val GENRE_TV_SCIFI_FANTASY: Int = 10765
    const val GENRE_TV_ACTION_ADVENTURE: Int = 10759
    const val LANG_JAPANESE: String = "ja"

    /** Исключённые жанры для комедийных мультсериалов для более взрослой аудитории (без 10762 Kids). */
    const val EXCLUDED_ADULT_ANIMATION_TV_GENRES_PARAM: String = "10762,10763,10764,10766,10767"

    /** Тематические ключевые слова TMDB для раздела «Документальное». */
    const val KEYWORDS_DOC_NATURE: String = "18330|221355|9902|18165|270|4627|284176"
    const val KEYWORDS_DOC_SPACE: String = "9882|3801|160330|15325|1432|204390"
    const val KEYWORDS_DOC_SCIENCE: String = "287067|6016|6012|1576|310|300837|195857"
    const val KEYWORDS_DOC_HISTORY_TV: String = "282633|1956|15012|383073|189119"
    const val KEYWORDS_DOC_BIO_MUSIC: String = "5565|283297"
    const val KEYWORDS_DOC_TRAVEL_SPORT: String = "9935|1963|333328"

    /** Минимальное число голосов для режима «Все релизы» при выборе жанра. */
    const val GENRE_ALL_MODE_MIN_VOTES: Int = 50

    data class DiscoverRule(
        val minVotes: Int? = null,
        val minRating: Double? = null,
        val originalLanguageParam: String? = null,
        val excludedGenresParam: String? = null,
        val useMovieReleaseLag: Boolean = false,
        val digitalOnly: Boolean = false,
        val useTvAirDateCutoff: Boolean = false,
        val lookbackDays: Long? = null,
        val withKeywordsParam: String? = null,
        val certificationCountry: String? = null,
        val certificationLte: String? = null
    )

    data class TrendingStrictRule(
        val coreMovieMinVotes: Int = 50,
        val coreMovieMinRating: Double = 5.8,
        val coreTvMinVotes: Int = 20,
        val coreTvMinRating: Double = 5.8,
        val globalMovieMinVotes: Int = 300,
        val globalMovieMinRating: Double = 6.8,
        val globalTvMinVotes: Int = 200,
        val globalTvMinRating: Double = 6.8,
        val minFallbackCount: Int = 12
    )

    data class NetworkStrictRule(
        val networkIds: String,
        val minVotes: Int,
        val minRating: Double,
        val includeKorean: Boolean = false,
        val koreanPostMinVotes: Int = 200,
        val koreanPostMinRating: Double = 6.8
    )

    // --- В тренде ---
    val TRENDING = TrendingStrictRule()

    // --- Свежие новинки ---
    val FRESH_MOVIES = DiscoverRule(
        minVotes = 60,
        minRating = 6.0,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_MOVIE_GENRES_PARAM,
        useMovieReleaseLag = false,
        digitalOnly = true,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )
    val FRESH_SERIES = DiscoverRule(
        minVotes = 25,
        minRating = 6.0,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_TV_GENRES_PARAM,
        useTvAirDateCutoff = true,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )

    // --- Популярные (без ограничения языка, полагаемся на minVotes) ---
    val POPULAR_MOVIES = DiscoverRule(
        minVotes = 150,
        minRating = 5.8,
        originalLanguageParam = null,
        excludedGenresParam = EXCLUDED_MOVIE_GENRES_PARAM,
        useMovieReleaseLag = false,
        digitalOnly = true
    )
    val POPULAR_SERIES = DiscoverRule(
        minVotes = 80,
        minRating = 6.0,
        originalLanguageParam = null,
        excludedGenresParam = EXCLUDED_TV_GENRES_PARAM,
        useTvAirDateCutoff = true
    )

    // --- Топ рейтинга (без ограничения языка, полагаемся на minVotes) ---
    val TOP_RATED_MOVIES = DiscoverRule(
        minVotes = 2000,
        originalLanguageParam = null,
        excludedGenresParam = EXCLUDED_MOVIE_GENRES_PARAM,
        useMovieReleaseLag = false
    )
    val TOP_RATED_SERIES = DiscoverRule(
        minVotes = 800,
        originalLanguageParam = null,
        excludedGenresParam = EXCLUDED_TV_GENRES_PARAM,
        useTvAirDateCutoff = true
    )

    // --- Платформы / сети ---
    val NETWORK_HBO = NetworkStrictRule(
        networkIds = NETWORK_HBO_MAX,
        minVotes = 20,
        minRating = 6.2
    )
    val NETWORK_APPLE = NetworkStrictRule(
        networkIds = NETWORK_APPLE_TV,
        minVotes = 20,
        minRating = 6.0
    )
    val NETWORK_NETFLIX_RULE = NetworkStrictRule(
        networkIds = NETWORK_NETFLIX,
        minVotes = 50,
        minRating = 6.2,
        includeKorean = true,
        koreanPostMinVotes = 200,
        koreanPostMinRating = 6.8
    )

    // --- Анимация (без ограничения языка, чтобы попадало аниме) ---
    val ANIMATION_MOVIES = DiscoverRule(
        minVotes = 100,
        minRating = 6.2,
        originalLanguageParam = null,
        excludedGenresParam = null,
        useMovieReleaseLag = false,
        digitalOnly = true
    )
    val ANIMATION_SERIES = DiscoverRule(
        minVotes = 30,
        minRating = 6.2,
        originalLanguageParam = null,
        excludedGenresParam = EXCLUDED_ANIMATION_TV_GENRES_PARAM,
        useTvAirDateCutoff = true
    )

    // --- Документальные ---
    val DOCUMENTARY_MOVIES = DiscoverRule(
        minVotes = 30,
        minRating = 6.2,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_DOC_MOVIE_GENRES_PARAM,
        useMovieReleaseLag = false,
        digitalOnly = true
    )
    val DOCUMENTARY_SERIES = DiscoverRule(
        minVotes = 20,
        minRating = 6.2,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_DOC_TV_GENRES_PARAM,
        useTvAirDateCutoff = true
    )

    // --- Раздел «Документальное» (тематические подборки, новинки, топ) ---
    val DOCUMENTARY_FRESH_MOVIES = DOCUMENTARY_MOVIES.copy(
        minVotes = 15,
        minRating = 6.0,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )
    val DOCUMENTARY_FRESH_SERIES = DOCUMENTARY_SERIES.copy(
        minVotes = 10,
        minRating = 6.0,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )
    val DOCUMENTARY_TOP_MOVIES = DOCUMENTARY_MOVIES.copy(
        minVotes = 150,
        minRating = null
    )
    val DOCUMENTARY_TOP_SERIES = DOCUMENTARY_SERIES.copy(
        minVotes = 80,
        minRating = null
    )
    val DOCUMENTARY_TOPIC_MOVIES = DOCUMENTARY_MOVIES.copy(
        minVotes = 20,
        minRating = 6.0
    )
    val DOCUMENTARY_TOPIC_SERIES = DOCUMENTARY_SERIES.copy(
        minVotes = 10,
        minRating = 6.0
    )

    // --- Раздел «Анимация» (мультфильмы, сериалы, аниме, детские, темы) ---
    val ANIMATION_FRESH_MOVIES = ANIMATION_MOVIES.copy(
        minVotes = 30,
        minRating = 6.0,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )
    val ANIMATION_FRESH_SERIES = ANIMATION_SERIES.copy(
        minVotes = 15,
        minRating = 6.0,
        lookbackDays = FRESH_LOOKBACK_DAYS
    )
    val ANIMATION_TOP_MOVIES = ANIMATION_MOVIES.copy(
        minVotes = 500,
        minRating = null
    )
    val ANIMATION_TOP_SERIES = ANIMATION_SERIES.copy(
        minVotes = 200,
        minRating = null
    )
    val ANIMATION_ANIME_MOVIES = ANIMATION_MOVIES.copy(
        minVotes = 50,
        minRating = 6.2,
        originalLanguageParam = LANG_JAPANESE
    )
    val ANIMATION_ANIME_SERIES = ANIMATION_SERIES.copy(
        minVotes = 30,
        minRating = 6.2,
        originalLanguageParam = LANG_JAPANESE
    )
    val ANIMATION_KIDS_MOVIES = ANIMATION_MOVIES.copy(
        minVotes = 50,
        minRating = 6.0,
        certificationCountry = "US",
        certificationLte = "G"
    )
    val ANIMATION_KIDS_SERIES = ANIMATION_SERIES.copy(
        minVotes = 20,
        minRating = 6.0
    )
    val ANIMATION_COMEDY_SERIES = ANIMATION_SERIES.copy(
        minVotes = 30,
        minRating = 6.0,
        excludedGenresParam = EXCLUDED_ADULT_ANIMATION_TV_GENRES_PARAM
    )
    val ANIMATION_TOPIC_MOVIES = ANIMATION_MOVIES.copy(
        minVotes = 50,
        minRating = 6.0
    )
    val ANIMATION_TOPIC_SERIES = ANIMATION_SERIES.copy(
        minVotes = 25,
        minRating = 6.0
    )

    // --- Жанровые подборки ---
    val GENRE_MOVIE = DiscoverRule(
        minVotes = 100,
        minRating = 6.0,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_MOVIE_GENRES_NO_ANIMATION_PARAM,
        useMovieReleaseLag = false,
        digitalOnly = true
    )
    val GENRE_TV = DiscoverRule(
        minVotes = 40,
        minRating = 6.0,
        originalLanguageParam = CORE_LANGUAGES_PARAM,
        excludedGenresParam = EXCLUDED_TV_GENRES_NO_ANIMATION_PARAM,
        useTvAirDateCutoff = true
    )
}
