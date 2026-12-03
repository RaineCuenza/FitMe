package com.fitme.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitme.app.FitMeApplication
import com.fitme.app.data.remote.WeatherResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val weather: WeatherResponse, val city: String) : WeatherUiState
    data class Error(val description: String) : WeatherUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FitMeApplication
    private val repository = app.weatherRepository
    private val settings = app.settingsRepository
    private val refreshTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val weather: StateFlow<WeatherUiState> = combine(
        settings.preferences
            .map { Triple(it.city, it.latitude, it.longitude) }
            .distinctUntilChanged(),
        refreshTrigger.onStart { emit(Unit) }
    ) { location, _ -> location }
        .flatMapLatest { location ->
            flow<WeatherUiState> {
                emit(WeatherUiState.Loading)
                try {
                    emit(
                        WeatherUiState.Ready(
                            repository.weather(location.second, location.third),
                            location.first
                        )
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emit(
                        WeatherUiState.Error(
                            "Weather unavailable. Check your internet connection and try again."
                        )
                    )
                }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            WeatherUiState.Loading
        )

    fun refresh() {
        refreshTrigger.tryEmit(Unit)
    }
}
