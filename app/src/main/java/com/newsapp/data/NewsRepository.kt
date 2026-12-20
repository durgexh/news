package com.newsapp.data

import com.newsapp.data.local.NewsDao
import com.newsapp.data.local.NewsEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewsRepository @Inject constructor(
    private val parser: RssParser,
    private val apiService: NewsApiService,
    private val newsDao: NewsDao
) {
    private data class FeedHealth(
        val consecutiveFailures: Int = 0,
        val cooldownUntilMs: Long = 0L
    )

    private val feedHealth = ConcurrentHashMap<String, FeedHealth>()

    companion object {
        private const val MAX_CONCURRENT_FEEDS = 12
        private const val FLUSH_INTERVAL_MS = 1200L
        private const val MAX_ARTICLES_PER_CATEGORY = 120
        private const val COOLDOWN_SHORT_MS = 3 * 60 * 1000L
        private const val COOLDOWN_LONG_MS = 10 * 60 * 1000L
        private const val MIN_PRIMARY_ITEMS_BEFORE_FALLBACK = 3
        private const val LOCAL_CATEGORY = NewsFeedCatalog.LOCAL

        private val NON_ALPHANUMERIC_REGEX = "\\W+".toRegex()
        private val STOP_WORDS = setOf(
            "about", "after", "again", "against", "before", "being", "between",
            "could", "during", "first", "found", "from", "have", "here", "into",
            "just", "last", "latest", "live", "more", "most", "much", "news",
            "over", "report", "reports", "said", "says", "some", "still", "than",
            "that", "their", "them", "then", "there", "these", "they", "this",
            "those", "through", "today", "under", "update", "updates", "very",
            "watch", "week", "were", "what", "when", "where", "which", "while",
            "will", "with", "would", "year", "years", "your"
        )
        private val TRACKING_PARAMS = setOf(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "mc_cid", "mc_eid", "ref", "oc", "smid"
        )
    }

    fun observeNews(category: String, country: String): Flow<List<NewsItem>> {
        return newsDao.getNewsByCategoryAndCountry(category, country).map { entities ->
            entities.map { it.toNewsItem() }
        }
    }

    fun observeLocalNews(city: String): Flow<List<NewsItem>> {
        return newsDao.getLocalNews(city, LOCAL_CATEGORY).map { entities ->
            entities.map { it.toNewsItem() }
        }
    }

    suspend fun refreshNews(
        sources: List<FeedSource>,
        category: String,
        country: String
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val eligibleSources = sources.filter { source ->
            source.isFallback || isHealthy(source.url, now)
        }.ifEmpty {
            // If everything was temporarily in cooldown, retry all sources
            sources
        }

        val collectedItems = mutableListOf<NewsItem>()
        var hasFlushedOnce = false
        var lastFlushMs = 0L
        var dirty = false

        val batchChannel = Channel<List<NewsItem>>(capacity = Channel.UNLIMITED)
        val semaphore = Semaphore(MAX_CONCURRENT_FEEDS)

        suspend fun flushToDb() {
            if (collectedItems.isEmpty()) return
            val merged = groupSimilarNews(collectedItems)
                .sortedWith(
                    compareByDescending<NewsItem> { it.publishedAt }
                        .thenByDescending { it.sources.size }
                        .thenByDescending { !it.imageUrl.isNullOrBlank() }
                )
                .take(MAX_ARTICLES_PER_CATEGORY)
            val entities = merged.map { item -> item.toEntity(category, country) }
            newsDao.replaceNewsForCategory(category, country, entities)
            hasFlushedOnce = true
            lastFlushMs = System.currentTimeMillis()
            dirty = false
        }

        coroutineScope {
            val producerJob = launch {
                try {
                    coroutineScope {
                        eligibleSources.forEach { source ->
                            launch {
                                semaphore.withPermit {
                                    val fetched = fetchAndTrack(source)
                                    if (fetched.isNotEmpty()) {
                                        batchChannel.send(fetched)
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    batchChannel.close()
                }
            }

            for (batch in batchChannel) {
                collectedItems.addAll(batch)
                dirty = true
                val elapsed = System.currentTimeMillis() - lastFlushMs
                if (!hasFlushedOnce || elapsed >= FLUSH_INTERVAL_MS) {
                    flushToDb()
                }
            }

            producerJob.join()
        }

        // Guaranteed fallback pass if primary sources returned very little or all failed
        if (collectedItems.size < MIN_PRIMARY_ITEMS_BEFORE_FALLBACK) {
            val fallback = NewsFeedCatalog.fallbackSearchFor(category, country)
            if (sources.none { it.url == fallback.url }) {
                val fallbackItems = parser.fetchFeed(fallback.url, fallback.name)
                if (fallbackItems.isNotEmpty()) {
                    collectedItems.addAll(fallbackItems)
                    dirty = true
                }
            }
        }

        if (dirty) {
            flushToDb()
        }

        if (collectedItems.isEmpty()) {
            throw Exception("Could not fetch any news for $category. Please check your connection.")
        }
    }

    suspend fun refreshLocalNews(city: String) = withContext(Dispatchers.IO) {
        val cleanCity = city.trim()
        if (cleanCity.isBlank()) {
            throw Exception("Please enter a valid city name.")
        }

        val urls = NewsFeedCatalog.localNewsUrls(cleanCity)
        val collected = mutableListOf<NewsItem>()

        for (url in urls) {
            val items = try {
                parser.fetchFeed(url, "$cleanCity News", maxItems = 50)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.isNotEmpty()) {
                collected.addAll(items)
                if (collected.size >= 10) break
            }
        }

        if (collected.isEmpty()) {
            throw Exception("No local news found for $cleanCity.")
        }

        val merged = groupSimilarNews(collected)
            .sortedByDescending { it.publishedAt }
            .take(MAX_ARTICLES_PER_CATEGORY)
        val entities = merged.map { item -> item.toEntity(LOCAL_CATEGORY, cleanCity) }
        newsDao.replaceLocalNews(cleanCity, LOCAL_CATEGORY, entities)
    }

    private suspend fun fetchAndTrack(source: FeedSource): List<NewsItem> {
        return try {
            val items = parser.fetchFeed(source.url, source.name)
            if (items.isNotEmpty()) {
                feedHealth.remove(source.url)
            } else if (!source.isFallback) {
                recordFailure(source.url)
            }
            items
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!source.isFallback) {
                recordFailure(source.url)
            }
            emptyList()
        }
    }

    private fun isHealthy(url: String, nowMs: Long): Boolean {
        val health = feedHealth[url] ?: return true
        return nowMs >= health.cooldownUntilMs
    }

    private fun recordFailure(url: String) {
        val now = System.currentTimeMillis()
        feedHealth.compute(url) { _, prev ->
            val failures = (prev?.consecutiveFailures ?: 0) + 1
            val cooldown = when {
                failures >= 4 -> now + COOLDOWN_LONG_MS
                failures >= 2 -> now + COOLDOWN_SHORT_MS
                else -> 0L
            }
            FeedHealth(failures, cooldown)
        }
    }

    internal fun groupSimilarNews(items: List<NewsItem>): List<NewsItem> {
        val grouped = ArrayList<NewsItem>(items.size)
        val tokenSets = ArrayList<Set<String>>(items.size)
        val linkToIndex = HashMap<String, Int>(items.size * 2)
        val invertedIndex = HashMap<String, MutableList<Int>>()

        for (item in items) {
            val normalizedLink = normalizeLink(item.link)
            val existingByLink = linkToIndex[normalizedLink]
            if (existingByLink != null) {
                grouped[existingByLink] = mergeItems(grouped[existingByLink], item)
                continue
            }

            val words = tokenize(item.title)
            var matchedIndex = -1

            if (words.size >= 2) {
                val candidateHits = HashMap<Int, Int>()
                for (word in words) {
                    val posting = invertedIndex[word] ?: continue
                    for (idx in posting) {
                        val hits = (candidateHits[idx] ?: 0) + 1
                        candidateHits[idx] = hits
                        if (hits >= 2) {
                            val existingWords = tokenSets[idx]
                            val minSize = minOf(words.size, existingWords.size)
                            if (minSize > 0 && hits.toDouble() / minSize > 0.6) {
                                matchedIndex = idx
                                break
                            }
                        }
                    }
                    if (matchedIndex != -1) break
                }
            }

            if (matchedIndex != -1) {
                grouped[matchedIndex] = mergeItems(grouped[matchedIndex], item)
                linkToIndex[normalizedLink] = matchedIndex
            } else {
                val newIndex = grouped.size
                grouped.add(item)
                tokenSets.add(words)
                linkToIndex[normalizedLink] = newIndex
                for (word in words) {
                    invertedIndex.getOrPut(word) { ArrayList() }.add(newIndex)
                }
            }
        }
        return grouped
    }

    private fun mergeItems(existing: NewsItem, incoming: NewsItem): NewsItem {
        val mergedSources = (existing.sources + incoming.sources)
            .distinctBy { it.name.lowercase(Locale.ENGLISH) }
        val bestImage = existing.imageUrl?.takeIf { it.isNotBlank() }
            ?: incoming.imageUrl?.takeIf { it.isNotBlank() }
        val useIncomingDate = incoming.publishedAt > existing.publishedAt
        return existing.copy(
            sources = mergedSources,
            imageUrl = bestImage,
            publishedAt = if (useIncomingDate) incoming.publishedAt else existing.publishedAt,
            pubDate = if (useIncomingDate) incoming.pubDate else existing.pubDate
        )
    }

    private fun tokenize(title: String): Set<String> {
        return title
            .lowercase(Locale.ENGLISH)
            .split(NON_ALPHANUMERIC_REGEX)
            .filter { it.length > 3 && it !in STOP_WORDS }
            .toSet()
    }

    private fun normalizeLink(rawLink: String): String {
        val trimmed = rawLink.trim()
        return try {
            val uri = URI(trimmed)
            val cleanQuery = uri.rawQuery
                ?.split('&')
                ?.filter { param ->
                    val key = param.substringBefore('=').lowercase(Locale.ENGLISH)
                    key.isNotEmpty() && key !in TRACKING_PARAMS
                }
                ?.joinToString("&")
                ?.takeIf { it.isNotBlank() }
            val path = uri.rawPath?.trimEnd('/') ?: ""
            buildString {
                append(uri.scheme?.lowercase(Locale.ENGLISH) ?: "https")
                append("://")
                append(uri.host?.lowercase(Locale.ENGLISH)?.removePrefix("www.") ?: "")
                append(path)
                if (cleanQuery != null) {
                    append('?')
                    append(cleanQuery)
                }
            }
        } catch (_: Exception) {
            trimmed.substringBefore('#').trimEnd('/')
        }
    }

    private fun NewsItem.toEntity(category: String, country: String): NewsEntity {
        return NewsEntity(
            link = link,
            title = title,
            sources = sources,
            imageUrl = imageUrl,
            pubDate = pubDate,
            publishedAt = publishedAt,
            category = category,
            country = country
        )
    }
}
