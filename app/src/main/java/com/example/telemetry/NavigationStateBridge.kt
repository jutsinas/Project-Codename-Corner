package com.example.telemetry

import com.example.data.DestinationPin
import com.example.data.NavigationRoute
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class CarAutoNavSnapshot(
    val activeRoute: NavigationRoute? = null,
    val currentStepIndex: Int = 0,
    val distanceToNextStepMeters: Double = 0.0,
    val remainingRouteMeters: Double = 0.0,
    val remainingRouteSeconds: Double = 0.0,
    val currentLat: Double = 54.6872,
    val currentLng: Double = 25.2797,
    val headingDeg: Double = 0.0,
    val speedKmh: Int = 0,
    val speedLimitKmh: Int = 50,
    val roadName: String = "",
    val homePin: DestinationPin? = null,
    val garagePin: DestinationPin? = null
)

sealed interface CarAutoCommand {
    data class StartRoute(val lat: Double, val lng: Double, val label: String) : CarAutoCommand
    data object StopRoute : CarAutoCommand
}

/**
 * Shared real-time bridge between the phone ViewModel, background location service,
 * and Android Auto head unit screen.
 */
object NavigationStateBridge {
    private val _snapshot = MutableStateFlow(CarAutoNavSnapshot())
    val snapshot: StateFlow<CarAutoNavSnapshot> = _snapshot.asStateFlow()

    private val _commands = MutableSharedFlow<CarAutoCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<CarAutoCommand> = _commands.asSharedFlow()

    private val _backgroundGpsSamples = MutableSharedFlow<GpsSample>(extraBufferCapacity = 16)
    val backgroundGpsSamples: SharedFlow<GpsSample> = _backgroundGpsSamples.asSharedFlow()

    fun updateSnapshot(updater: (CarAutoNavSnapshot) -> CarAutoNavSnapshot) {
        _snapshot.value = updater(_snapshot.value)
    }

    fun sendCommand(command: CarAutoCommand) {
        _commands.tryEmit(command)
    }

    fun emitBackgroundGps(sample: GpsSample) {
        _backgroundGpsSamples.tryEmit(sample)
    }
}
