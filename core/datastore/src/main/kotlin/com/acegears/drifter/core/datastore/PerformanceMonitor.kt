package com.acegears.drifter.core.datastore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.acegears.drifter.core.common.DeviceLoad
import com.acegears.drifter.core.common.PerformanceMode
import com.acegears.drifter.core.common.PerformancePlan
import com.acegears.drifter.core.common.PerformancePolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Decides how much decoration may run: the performance mode from Settings together with the
 * phone's battery saver, how hot Android says the phone is, and whether an export or a
 * recording is running. The decision itself is [PerformancePolicy] (pure, tested); this
 * class only listens. It listens only while something is collecting [plan].
 */
@Singleton
class PerformanceMonitor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    preferences: UserPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val heavyWork = MutableStateFlow(false)

    /** Told by the app while an export or a recording is running. */
    fun setHeavyWork(running: Boolean) {
        heavyWork.value = running
    }

    private val batterySaver: Flow<Boolean> = callbackFlow {
        val power = context.getSystemService(PowerManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(power?.isPowerSaveMode == true)
            }
        }
        // Sent by the system only; no other app can deliver it to this receiver.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        trySend(power?.isPowerSaveMode == true)
        awaitClose { context.unregisterReceiver(receiver) }
    }

    /** Android's thermal status, 0 (none) to 6. Always 0 before Android 10, which does not report it. */
    private val thermal: Flow<Int> = callbackFlow {
        val power = context.getSystemService(PowerManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power != null) {
            val listener = PowerManager.OnThermalStatusChangedListener { status -> trySend(status) }
            power.addThermalStatusListener(context.mainExecutor, listener)
            trySend(power.currentThermalStatus)
            awaitClose { power.removeThermalStatusListener(listener) }
        } else {
            trySend(0)
            awaitClose { }
        }
    }

    val plan: StateFlow<PerformancePlan> = combine(
        preferences.preferences.map { PerformanceMode.fromKey(it.performanceMode) }.distinctUntilChanged(),
        batterySaver,
        thermal,
        heavyWork,
    ) { mode, saving, heat, busy -> PerformancePolicy.plan(mode, DeviceLoad(batterySaver = saving, thermal = heat, heavyWork = busy)) }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), PerformancePlan())
}
