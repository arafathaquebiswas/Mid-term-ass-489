package com.cse489.smartlandmarks.domain

enum class SortOrder(val label: String) {
    SCORE_HIGH_TO_LOW("Highest score first"),
    SCORE_LOW_TO_HIGH("Lowest score first"),
}

/**
 * Filters by minimum score (inclusive; null = no filter) and sorts by score, ties broken by title.
 * Landmarks whose score the server did not send always come last and never pass a score filter.
 */
fun applySortAndFilter(items: List<Landmark>, order: SortOrder, minScore: Double?): List<Landmark> {
    val filtered = if (minScore == null) items else items.filter { it.score != null && it.score >= minScore }
    val byTitle = compareBy<Landmark, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
    val (scored, unscored) = filtered.partition { it.score != null }
    val sorted = when (order) {
        SortOrder.SCORE_HIGH_TO_LOW -> scored.sortedWith(compareByDescending<Landmark> { it.score }.then(byTitle))
        SortOrder.SCORE_LOW_TO_HIGH -> scored.sortedWith(compareBy<Landmark> { it.score }.then(byTitle))
    }
    return sorted + unscored.sortedWith(byTitle)
}
