package com.example.airlinkx.action

import com.example.airlinkx.core.domain.ActionCategory
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.GestureLifecycleState
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.vision.ConfirmedGestureEvent

data class ResolvedActionInvocation(
    val gesture: GestureType,
    val action: AirActionType,
    val rule: GestureRuleConfig,
    val requiresConfirmation: Boolean,
    val isSecondary: Boolean = false
)

/**
 * Resolves gesture events against active profile rules while enforcing:
 * - Per-rule cooldowns
 * - Hold / Release / Double-recognition dispatching
 * - Conflict exclusion (never executing two incompatible actions from the same gesture sequence)
 */
class ActionConflictResolver {

    private val lastActionTriggerMs = mutableMapOf<AirActionType, Long>()
    private val lastGestureTriggerMs = mutableMapOf<GestureType, Long>()
    private val lastDoubleTapWindowMs = mutableMapOf<GestureType, Long>()

    private var lastSequenceGesture: GestureType = GestureType.NONE
    private var lastSequenceTimeMs: Long? = null

    fun reset() {
        lastActionTriggerMs.clear()
        lastGestureTriggerMs.clear()
        lastDoubleTapWindowMs.clear()
        lastSequenceGesture = GestureType.NONE
        lastSequenceTimeMs = null
    }

    fun resolve(
        event: ConfirmedGestureEvent,
        rules: List<GestureRuleConfig>
    ): List<ResolvedActionInvocation> {
        val now = event.timestampMs

        // Suppress subordinate static/grab gestures right after a higher-priority sequence fires
        if (event.gesture == GestureType.GRABSHOT_SEQUENCE || event.gesture == GestureType.AIR_TRANSFER_SEQUENCE) {
            lastSequenceGesture = event.gesture
            lastSequenceTimeMs = now
        } else if (
            lastSequenceTimeMs != null &&
            now - (lastSequenceTimeMs ?: now) < 950L &&
            (lastSequenceGesture == GestureType.GRABSHOT_SEQUENCE || lastSequenceGesture == GestureType.AIR_TRANSFER_SEQUENCE) &&
            (event.gesture == GestureType.CLOSED_FIST || event.gesture == GestureType.GRAB ||
                event.gesture == GestureType.RELEASE || event.gesture == GestureType.OPEN_PALM)
        ) {
            return emptyList()
        }

        val matchingRules = rules.filter { it.enabled && it.gesture == event.gesture }
        if (matchingRules.isEmpty()) return emptyList()

        val results = mutableListOf<ResolvedActionInvocation>()
        val usedCategories = mutableSetOf<ActionCategory>()

        for (rule in matchingRules) {
            if (event.confidence < rule.sensitivity * 0.8f && event.gesture != GestureType.MOVE) {
                continue
            }

            val actionToRun = when (event.lifecycleState) {
                GestureLifecycleState.HELD -> rule.holdAction.takeIf { it != AirActionType.NONE } ?: continue
                GestureLifecycleState.ENDED -> rule.releaseAction.takeIf { it != AirActionType.NONE } ?: continue
                GestureLifecycleState.BEGINNING -> {
                    if (rule.doubleTriggerEnabled) {
                        val prevTap = lastDoubleTapWindowMs[event.gesture]
                        lastDoubleTapWindowMs[event.gesture] = now
                        if (prevTap == null || now - prevTap > 900L) {
                            // Wait for second recognition
                            continue
                        }
                        lastDoubleTapWindowMs.remove(event.gesture)
                    }
                    rule.primaryAction
                }
                else -> continue
            }

            if (actionToRun == AirActionType.NONE) continue

            // Conflict check: never run two actions in the same exclusive category or incompatible pairs
            if (hasCategoryConflict(actionToRun.category, usedCategories)) continue

            val lastGesture = lastGestureTriggerMs[event.gesture]
            val lastAction = lastActionTriggerMs[actionToRun]
            if ((lastGesture != null && now - lastGesture < rule.cooldownMs) ||
                (lastAction != null && now - lastAction < rule.cooldownMs)
            ) {
                continue
            }

            lastGestureTriggerMs[event.gesture] = now
            lastActionTriggerMs[actionToRun] = now
            usedCategories.add(actionToRun.category)

            results.add(
                ResolvedActionInvocation(
                    gesture = event.gesture,
                    action = actionToRun,
                    rule = rule,
                    requiresConfirmation = rule.requiresConfirmation
                )
            )

            // Optional compatible secondary action
            val secondary = rule.secondaryAction
            if (
                secondary != AirActionType.NONE &&
                !hasCategoryConflict(secondary.category, usedCategories) &&
                areActionsCompatible(actionToRun, secondary)
            ) {
                usedCategories.add(secondary.category)
                results.add(
                    ResolvedActionInvocation(
                        gesture = event.gesture,
                        action = secondary,
                        rule = rule,
                        requiresConfirmation = rule.requiresConfirmation,
                        isSecondary = true
                    )
                )
            }
        }
        return results
    }

    private fun hasCategoryConflict(cat: ActionCategory, used: Set<ActionCategory>): Boolean {
        if (cat in used) return true
        // Screenshot and Transfer capture workflows shouldn't fire simultaneously from one gesture
        if (cat == ActionCategory.SCREENSHOT && ActionCategory.TRANSFER in used) return true
        if (cat == ActionCategory.TRANSFER && ActionCategory.SCREENSHOT in used) return true
        return false
    }

    fun areActionsCompatible(a: AirActionType, b: AirActionType): Boolean {
        if (a == b) return false
        if (a.category == b.category) return false
        val exclusive = setOf(ActionCategory.SCREENSHOT, ActionCategory.TRANSFER)
        if (a.category in exclusive && b.category in exclusive) return false
        return true
    }
}
