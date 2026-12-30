package com.vibex.vibes.data.tmdb

/**
 * Стабильные идентификаторы фидов каталога для каруселей и экрана сетки «Ещё».
 */
object CatalogFeeds {
    const val TRENDING = "trending"
    const val FRESH_ALL = "fresh_all"
    const val FRESH_MOVIES = "fresh_movies"
    const val FRESH_SERIES = "fresh_series"
    const val NETWORK_HBO = "network_hbo"
    const val NETWORK_APPLE = "network_apple"
    const val NETWORK_NETFLIX = "network_netflix"
    const val POPULAR_MOVIES = "popular_movies"
    const val POPULAR_SERIES = "popular_series"
    const val TOP_MOVIES = "top_movies"
    const val TOP_SERIES = "top_series"
    const val ANIMATION_ALL = "animation_all"
    const val ANIMATION_MOVIES = "animation_movies"
    const val DOCUMENTARY_ALL = "documentary_all"

    // Раздел «Документальное»
    const val DOC_FRESH_ALL = "doc_fresh_all"
    const val DOC_TOP_ALL = "doc_top_all"

    // Раздел «Анимация»
    const val ANIM_FRESH_ALL = "anim_fresh_all"
    const val ANIM_SERIES = "anim_series"
    const val ANIM_TOP_ALL = "anim_top_all"
    const val ANIM_TOP_MOVIES = "anim_top_movies"
    const val ANIM_TOP_SERIES = "anim_top_series"
    const val ANIM_ANIME_MOVIES = "anim_anime_movies"
    const val ANIM_ANIME_SERIES = "anim_anime_series"
    const val ANIM_KIDS_ALL = "anim_kids_all"
    const val ANIM_KIDS_MOVIES = "anim_kids_movies"
    const val ANIM_KIDS_SERIES = "anim_kids_series"
    const val ANIM_COMEDY_SERIES = "anim_comedy_series"
    const val ANIM_FAMILY_MOVIES = "anim_family_movies"

    val DOC_TOPICS: List<Pair<Int, String>> = listOf(
        0 to "Все",
        1 to "Природа и животные",
        2 to "Космос",
        3 to "Наука",
        4 to "История",
        5 to "Криминал",
        6 to "Биографии и музыка",
        7 to "Путешествия и спорт"
    )

    val ANIMATION_TOPICS: List<Pair<Int, String>> = listOf(
        0 to "Все",
        1 to "Мультфильмы",
        2 to "Мультсериалы",
        3 to "Аниме",
        4 to "Детские",
        5 to "Семейные",
        6 to "Фантастика",
        7 to "Комедии",
        8 to "Боевик и приключения"
    )

    fun movieGenre(genreId: Int): String = "genre_movie:$genreId"
    fun tvGenre(genreId: Int): String = "genre_tv:$genreId"

    fun docTopicAll(topicId: Int): String = "doc_topic_all:$topicId"
    fun docTopicMovies(topicId: Int): String = "doc_topic_movie:$topicId"
    fun docTopicSeries(topicId: Int): String = "doc_topic_tv:$topicId"

    fun animTopicMovies(topicId: Int): String = "anim_topic_movie:$topicId"
    fun animTopicSeries(topicId: Int): String = "anim_topic_tv:$topicId"
}
