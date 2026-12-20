package com.newsapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.newsapp.data.NewsFeedCatalog
import com.newsapp.data.NewsRepository
import com.newsapp.ui.NewsUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NewsViewModel @Inject constructor(
    private val repository: NewsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<NewsUiState>(NewsUiState.Loading)
    val uiState: StateFlow<NewsUiState> = _uiState

    val supportedCountries = NewsFeedCatalog.feeds.keys.toList()

    private val _selectedCountry = MutableStateFlow(NewsFeedCatalog.GLOBAL)
    val selectedCountry: StateFlow<String> = _selectedCountry

    private val _categories = MutableStateFlow(
        NewsFeedCatalog.feeds[NewsFeedCatalog.GLOBAL]?.keys?.toList() ?: emptyList()
    )
    val categories: StateFlow<List<String>> = _categories

    private val _selectedCategory = MutableStateFlow("All News")
    val selectedCategory: StateFlow<String> = _selectedCategory

    private val _localCity = MutableStateFlow<String?>(null)
    val localCity: StateFlow<String?> = _localCity

    private val _isDarkTheme = MutableStateFlow(true)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme

    private var fetchJob: Job? = null

    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    init {
        fetchNews("All News", NewsFeedCatalog.GLOBAL, isUserRefresh = false)
    }

    fun selectCountry(country: String) {
        if (_selectedCountry.value != country) {
            _selectedCountry.value = country
            val newCategories = NewsFeedCatalog.feeds[country]?.keys?.toList() ?: emptyList()
            _categories.value = newCategories
            val defaultCategory = newCategories.firstOrNull() ?: ""
            _selectedCategory.value = defaultCategory

            if (defaultCategory.isNotEmpty()) {
                fetchNews(defaultCategory, country, isUserRefresh = false)
            } else {
                _uiState.value = NewsUiState.Success(emptyList())
            }
        }
    }

    fun selectCategory(category: String) {
        if (_selectedCategory.value != category) {
            _selectedCategory.value = category
            fetchNews(category, _selectedCountry.value, isUserRefresh = false)
        }
    }

    fun setLocalCity(city: String) {
        _localCity.value = city
        if (_selectedCountry.value == NewsFeedCatalog.LOCAL) {
            fetchNews(_selectedCategory.value, NewsFeedCatalog.LOCAL, isUserRefresh = false)
        }
    }

    fun refreshNews() {
        fetchNews(_selectedCategory.value, _selectedCountry.value, isUserRefresh = true)
    }

    private fun fetchNews(category: String, country: String, isUserRefresh: Boolean) {
        fetchJob?.cancel()

        val currentState = _uiState.value
        if (isUserRefresh && currentState is NewsUiState.Success && currentState.news.isNotEmpty()) {
            _uiState.value = currentState.copy(isRefreshing = true)
        } else {
            _uiState.value = NewsUiState.Loading
        }

        fetchJob = viewModelScope.launch {
            var refreshFinished = false

            if (country == NewsFeedCatalog.LOCAL) {
                val city = _localCity.value
                if (city.isNullOrBlank()) {
                    _uiState.value = NewsUiState.Success(emptyList(), isRefreshing = false)
                    return@launch
                }

                val observerJob = launch {
                    repository.observeLocalNews(city).collect { cachedNews ->
                        if (cachedNews.isNotEmpty()) {
                            _uiState.value = NewsUiState.Success(
                                news = cachedNews,
                                isRefreshing = !refreshFinished
                            )
                        }
                    }
                }

                try {
                    repository.refreshLocalNews(city)
                } catch (e: CancellationException) {
                    observerJob.cancel()
                    throw e
                } catch (e: Exception) {
                    if (_uiState.value !is NewsUiState.Success) {
                        _uiState.value = NewsUiState.Error(e.message ?: "Failed to fetch local news.")
                    }
                } finally {
                    refreshFinished = true
                    val latest = _uiState.value
                    if (latest is NewsUiState.Success) {
                        _uiState.value = latest.copy(isRefreshing = false)
                    }
                }
            } else {
                val sources = NewsFeedCatalog.feeds[country]?.get(category) ?: emptyList()
                if (sources.isEmpty()) {
                    _uiState.value = NewsUiState.Success(emptyList(), isRefreshing = false)
                    return@launch
                }

                val observerJob = launch {
                    repository.observeNews(category, country).collect { cachedNews ->
                        if (cachedNews.isNotEmpty()) {
                            _uiState.value = NewsUiState.Success(
                                news = cachedNews,
                                isRefreshing = !refreshFinished
                            )
                        }
                    }
                }

                try {
                    repository.refreshNews(sources, category, country)
                } catch (e: CancellationException) {
                    observerJob.cancel()
                    throw e
                } catch (e: Exception) {
                    if (_uiState.value !is NewsUiState.Success) {
                        _uiState.value = NewsUiState.Error(e.message ?: "Failed to load news stream.")
                    }
                } finally {
                    refreshFinished = true
                    val latest = _uiState.value
                    if (latest is NewsUiState.Success) {
                        _uiState.value = latest.copy(isRefreshing = false)
                    }
                }
            }
        }
    }
}
