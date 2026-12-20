package com.newsapp.ui

import com.newsapp.data.NewsItem

sealed class NewsUiState {
    object Loading : NewsUiState()
    data class Success(
        val news: List<NewsItem>,
        val isRefreshing: Boolean = false
    ) : NewsUiState()
    data class Error(val message: String) : NewsUiState()
}
