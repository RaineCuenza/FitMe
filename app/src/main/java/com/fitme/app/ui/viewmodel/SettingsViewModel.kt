package com.fitme.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitme.app.FitMeApplication
import com.fitme.app.data.local.UserPreferences
import com.fitme.app.data.remote.CityLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FitMeApplication
    private val settings = app.settingsRepository
    private val weatherRepository = app.weatherRepository

    val preferences = settings.preferences.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UserPreferences()
    )
    val loaded = preferences.map { it.isLoaded }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val isDarkMode = settings.isDarkMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _cities = MutableStateFlow<List<CityLocation>>(emptyList())
    val cities: StateFlow<List<CityLocation>> = _cities.asStateFlow()
    private val _locationError = MutableStateFlow<String?>(null)
    val locationError: StateFlow<String?> = _locationError.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()
    private var citySearchJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.map { it.ownerUid }.distinctUntilChanged().collect {
                citySearchJob?.cancel()
                citySearchJob = null
                _cities.value = emptyList()
                _locationError.value = null
                _searching.value = false
            }
        }
    }

    fun searchCities(query: String) {
        citySearchJob?.cancel()
        _cities.value = emptyList()
        _locationError.value = null
        if (query.trim().length < 2) {
            _searching.value = false
            return
        }
        val ownerUid = preferences.value.ownerUid ?: return
        citySearchJob = viewModelScope.launch {
            _searching.value = true
            try {
                val results = weatherRepository.searchCities(query)
                if (preferences.value.ownerUid != ownerUid) return@launch
                _cities.value = results
                if (results.isEmpty()) _locationError.value = "No matching cities found."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (preferences.value.ownerUid == ownerUid) {
                    _locationError.value = "Unable to search cities. Check your connection."
                }
            } finally {
                if (preferences.value.ownerUid == ownerUid) _searching.value = false
            }
        }
    }

    fun chooseCity(city: CityLocation) {
        citySearchJob?.cancel()
        _cities.value = emptyList()
        _locationError.value = null
        update { settings.setCity(city.displayName, city.latitude, city.longitude) }
    }

    val saveError = settings.syncError
    fun dismissSaveError() { saveError.value = null }
    private fun update(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block(); saveError.value = null }
            catch (e: Exception) {
                if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                saveError.value = com.fitme.app.data.repository.operationMessage(e)
            }
        }
    }
    fun setDarkMode(enabled: Boolean) = update { settings.setDarkMode(enabled) }
    fun setStyles(styles: Set<String>) = update { settings.setStyles(styles) }
    fun completeOnboarding() = update { settings.completeOnboarding() }
    fun setStyle(style: String) = update { settings.setStyle(style) }
    fun setOccasion(occasion: String) = update { settings.setOccasion(occasion) }
}
