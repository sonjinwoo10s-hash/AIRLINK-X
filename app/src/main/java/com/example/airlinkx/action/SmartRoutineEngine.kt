package com.example.airlinkx.action

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.SmartRoutineConditionType
import com.example.airlinkx.core.domain.SmartRoutineConfig
import com.example.airlinkx.core.domain.SmartRoutineTriggerType
import com.example.airlinkx.data.db.SmartRoutineRepository
import com.example.airlinkx.pointer.AirLinkAccessibilityService
import com.example.airlinkx.voice.LinoTextNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

data class SmartRoutineExecutionResult(
    val routine: SmartRoutineConfig,
    val executed: Boolean,
    val requiresConfirmation: Boolean,
    val message: String
)

/**
 * Evaluates and executes multi-step Smart Routines with explicit safety confirmations,
 * trigger cooldowns, and real hardware condition checks.
 */
class SmartRoutineEngine(
    private val context: Context,
    private val repository: SmartRoutineRepository,
    private val dispatcher: AirActionDispatcher
) {
    companion object {
        private const val ROUTINE_COOLDOWN_MS = 3_000L
    }

    private val _pendingConfirmation = MutableStateFlow<SmartRoutineConfig?>(null)
    val pendingConfirmation: StateFlow<SmartRoutineConfig?> = _pendingConfirmation.asStateFlow()

    suspend fun onGestureTriggered(gesture: GestureType, pointerX: Float, pointerY: Float): List<SmartRoutineExecutionResult> {
        return evaluateAndRun(
            triggerType = SmartRoutineTriggerType.GESTURE,
            matcher = { it.triggerValue.equals(gesture.name, ignoreCase = true) },
            pointerX = pointerX,
            pointerY = pointerY
        )
    }

    suspend fun onVoicePhraseTriggered(rawPhrase: String): List<SmartRoutineExecutionResult> {
        val norm = LinoTextNormalizer.normalize(rawPhrase)
        if (norm.isBlank()) return emptyList()
        return evaluateAndRun(
            triggerType = SmartRoutineTriggerType.VOICE_PHRASE,
            matcher = {
                val target = LinoTextNormalizer.normalize(it.triggerValue)
                target.isNotBlank() && (norm == target || norm.contains(target))
            }
        )
    }

    suspend fun onDeviceConnected(peerNameOrId: String): List<SmartRoutineExecutionResult> {
        return evaluateAndRun(
            triggerType = SmartRoutineTriggerType.DEVICE_CONNECTED,
            matcher = { it.triggerValue.isBlank() || peerNameOrId.contains(it.triggerValue, ignoreCase = true) }
        )
    }

    suspend fun executeRoutineNow(routine: SmartRoutineConfig, bypassConfirmation: Boolean = false): SmartRoutineExecutionResult {
        if (!bypassConfirmation && routine.requiresConfirmation) {
            _pendingConfirmation.value = routine
            return SmartRoutineExecutionResult(
                routine = routine,
                executed = false,
                requiresConfirmation = true,
                message = "Confirmation required for routine: ${routine.name}"
            )
        }
        val ok = dispatcher.dispatchSequence(
            actions = routine.actionSequence,
            profileName = "Routine: ${routine.name}",
            parameter = routine.actionParameter
        )
        if (routine.id > 0) {
            repository.updateLastTriggered(routine.id, System.currentTimeMillis())
        }
        return SmartRoutineExecutionResult(
            routine = routine,
            executed = ok,
            requiresConfirmation = false,
            message = if (ok) "Executed routine: ${routine.name}" else "Routine completed with partial/no actions"
        )
    }

    suspend fun resolvePendingConfirmation(approved: Boolean): SmartRoutineExecutionResult? {
        val routine = _pendingConfirmation.value ?: return null
        _pendingConfirmation.value = null
        return if (approved) {
            executeRoutineNow(routine, bypassConfirmation = true)
        } else {
            SmartRoutineExecutionResult(routine, executed = false, requiresConfirmation = false, message = "Routine canceled: ${routine.name}")
        }
    }

    fun isConditionSatisfied(condition: SmartRoutineConditionType, hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        return when (condition) {
            SmartRoutineConditionType.NONE -> true
            SmartRoutineConditionType.WIFI_CONNECTED -> {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val net = cm?.activeNetwork
                val caps = cm?.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            SmartRoutineConditionType.CHARGING_ONLY -> {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                bm?.isCharging == true
            }
            SmartRoutineConditionType.ACCESSIBILITY_ACTIVE -> AirLinkAccessibilityService.instance != null
            SmartRoutineConditionType.TIME_DAYTIME -> hourOfDay in 6..19
            SmartRoutineConditionType.TIME_NIGHTTIME -> hourOfDay !in 6..19
        }
    }

    private suspend fun evaluateAndRun(
        triggerType: SmartRoutineTriggerType,
        matcher: (SmartRoutineConfig) -> Boolean,
        pointerX: Float = 0.5f,
        pointerY: Float = 0.5f
    ): List<SmartRoutineExecutionResult> {
        val now = System.currentTimeMillis()
        val matching = repository.getAll().filter { routine ->
            routine.enabled &&
                routine.triggerType == triggerType &&
                (now - routine.lastTriggeredMs) >= ROUTINE_COOLDOWN_MS &&
                matcher(routine) &&
                isConditionSatisfied(routine.conditionType)
        }
        val results = mutableListOf<SmartRoutineExecutionResult>()
        for (routine in matching) {
            if (routine.requiresConfirmation) {
                _pendingConfirmation.value = routine
                results += SmartRoutineExecutionResult(routine, executed = false, requiresConfirmation = true, message = "Confirm routine: ${routine.name}")
            } else {
                val ok = dispatcher.dispatchSequence(
                    actions = routine.actionSequence,
                    profileName = "Routine: ${routine.name}",
                    parameter = routine.actionParameter,
                    pointerX = pointerX,
                    pointerY = pointerY
                )
                if (routine.id > 0) {
                    repository.updateLastTriggered(routine.id, now)
                }
                results += SmartRoutineExecutionResult(routine, executed = ok, requiresConfirmation = false, message = "Executed routine: ${routine.name}")
            }
        }
        return results
    }
}
