package com.danilkinkin.buckwheat.wealth.networth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class NetWorthViewModel @Inject constructor(
    private val repository: NetWorthRepository,
) : ViewModel() {
    private val _snapshot = MutableStateFlow<NetWorthSnapshot?>(null)
    val snapshot: StateFlow<NetWorthSnapshot?> = _snapshot

    fun refresh(asOf: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            runCatching { repository.snapshot(asOf) }
                .onSuccess { _snapshot.value = it }
        }
    }
}
