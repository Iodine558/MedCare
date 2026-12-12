package com.example.medcare.ui.state

/**
 * Shared UI state model covering loading, empty, error, offline, and success states
 * across Patient, Doctor, and Admin screens.
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Empty(
        val title: String,
        val message: String,
        val actionLabel: String? = null
    ) : UiState<Nothing>

    data class Error(
        val title: String,
        val message: String,
        val isOffline: Boolean = false
    ) : UiState<Nothing>
}
