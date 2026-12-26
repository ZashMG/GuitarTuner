package cz.zashmg.guitartuner

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** @param selected manually chosen string, or null in automatic mode */
data class TunerState(
    val instrument: Instrument,
    val selected: InstrumentString? = null,
    val reading: Reading? = null,
    val microphoneFailed: Boolean = false,
) {
    val auto: Boolean get() = selected == null
}

class TunerViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("tuner", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(TunerState(loadInstrument()))
    val state: StateFlow<TunerState> = _state.asStateFlow()

    // The engine is only touched on the main thread: pitches are collected in viewModelScope.
    private var engine = TunerEngine(_state.value.instrument.strings, selected = null)
    private var listening: Job? = null

    fun startListening() {
        val previous = listening
        _state.update { it.copy(microphoneFailed = false) }
        listening = viewModelScope.launch {
            previous?.cancelAndJoin()
            microphonePitches(getApplication())
                .catch { _state.update { it.copy(reading = null, microphoneFailed = true) } }
                .collect { pitch -> _state.update { it.copy(reading = engine.process(pitch)) } }
        }
    }

    fun stopListening() {
        listening?.cancel()
        configure(_state.value.instrument, _state.value.selected)
    }

    fun selectInstrument(instrument: Instrument) {
        if (instrument == _state.value.instrument) return
        preferences.edit { putString(KEY_INSTRUMENT, instrument.name) }
        configure(instrument, if (_state.value.auto) null else instrument.strings.first())
    }

    /** Choosing a string switches to manual mode. */
    fun selectString(string: InstrumentString) = configure(_state.value.instrument, string)

    fun setAuto(auto: Boolean) {
        val state = _state.value
        val string = if (auto) null else state.reading?.string ?: state.instrument.strings.first()
        configure(state.instrument, string)
    }

    private fun configure(instrument: Instrument, selected: InstrumentString?) {
        engine = TunerEngine(instrument.strings, selected)
        _state.update { it.copy(instrument = instrument, selected = selected, reading = null) }
    }

    private fun loadInstrument(): Instrument {
        val saved = preferences.getString(KEY_INSTRUMENT, null)
        return Instrument.entries.find { it.name == saved } ?: Instrument.GUITAR_6
    }

    private companion object {
        const val KEY_INSTRUMENT = "instrument"
    }
}
