package com.newsapp.data.local

import androidx.room.Entity
import com.newsapp.data.NewsItem
import com.newsapp.data.SourceInfo

@Entity(
    tableName = "news_articles",
    primaryKeys = ["link", "category", "country"]
)
data class NewsEntity(
    val link: String,
    val title: String,
    val sources: List<SourceInfo>,
    val imageUrl: String?,
    val pubDate: String,
    val publishedAt: Long = 0L,
    val category: String,
    val country: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toNewsItem(): NewsItem {
        return NewsItem(
            title = title,
            link = link,
            sources = sources,
            imageUrl = imageUrl,
            pubDate = pubDate,
            publishedAt = publishedAt
        )
    }
}
