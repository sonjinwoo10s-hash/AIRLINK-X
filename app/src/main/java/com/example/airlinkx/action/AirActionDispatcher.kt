package com.example.airlinkx.action

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.data.db.ActionLogDao
import com.example.airlinkx.data.db.ActionLogEntity
import com.example.airlinkx.pointer.AirLinkAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed class WorkspaceCommand {
    data class Scroll(val deltaX: Float, val deltaY: Float) : WorkspaceCommand()
    data class PageMove(val forward: Boolean) : WorkspaceCommand()
    data object NavigateBack : WorkspaceCommand()
    data object RequestScreenshot : WorkspaceCommand()
    data object PreviewLatestScreenshot : WorkspaceCommand()
    data object SaveLatestScreenshot : WorkspaceCommand()
    data object ShareLatestScreenshot : WorkspaceCommand()
    data object CancelScreenshot : WorkspaceCommand()
    data object GrabTransferContent : WorkspaceCommand()
    data object SelectTransferReceiver : WorkspaceCommand()
    data object StartTransfer : WorkspaceCommand()
    data object PauseTransfer : WorkspaceCommand()
    data object ResumeTransfer : WorkspaceCommand()
    data object CancelTransfer : WorkspaceCommand()
    data class PointerClick(val x: Float, val y: Float) : WorkspaceCommand()
    data class PointerLongPress(val x: Float, val y: Float) : WorkspaceCommand()
    data class PointerDrag(val x: Float, val y: Float) : WorkspaceCommand()
    data class MediaStateChanged(val statusText: String) : WorkspaceCommand()
}

class AirActionDispatcher(
    private val context: Context,
    private val actionLogDao: ActionLogDao
) {
    private val _commands = MutableSharedFlow<WorkspaceCommand>(extraBufferCapacity = 32)
    val commands: SharedFlow<WorkspaceCommand> = _commands.asSharedFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var lastDragStart: Pair<Float, Float>? = null

    suspend fun dispatch(
        invocation: ResolvedActionInvocation,
        profileName: String,
        pointerX: Float,
        pointerY: Float,
        scrollMultiplier: Float = 1.0f
    ): Boolean {
        val action = invocation.action
        var detail = ""
        val ok = when (action) {
            AirActionType.NONE -> false
            AirActionType.MEDIA_PLAY -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "Media Play").also { detail = "KEYCODE_MEDIA_PLAY" }
            AirActionType.MEDIA_PAUSE -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "Media Pause").also { detail = "KEYCODE_MEDIA_PAUSE" }
            AirActionType.MEDIA_TOGGLE_PLAY_PAUSE -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Play/Pause").also { detail = "KEYCODE_MEDIA_PLAY_PAUSE" }
            AirActionType.MEDIA_NEXT_TRACK -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Next Track").also { detail = "KEYCODE_MEDIA_NEXT" }
            AirActionType.MEDIA_PREVIOUS_TRACK -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Prev Track").also { detail = "KEYCODE_MEDIA_PREVIOUS" }
            AirActionType.MEDIA_VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE).also { detail = "Volume +1" }
            AirActionType.MEDIA_VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER).also { detail = "Volume -1" }
            AirActionType.NAV_BACK -> {
                val emitted = _commands.tryEmit(WorkspaceCommand.NavigateBack)
                val external = AirLinkAccessibilityService.instance?.performGlobalBack() ?: false
                detail = if (external) "Back (In-app + Accessibility GLOBAL_ACTION_BACK)" else "In-app Navigate Back"
                emitted || external
            }
            AirActionType.NAV_SCROLL_UP -> {
                val external = AirLinkAccessibilityService.instance?.dispatchScroll(up = true) ?: false
                _commands.tryEmit(WorkspaceCommand.Scroll(0f, -380f * scrollMultiplier))
                detail = if (external) "In-app + Accessibility scroll up" else "In-app scroll up"
                true
            }
            AirActionType.NAV_SCROLL_DOWN -> {
                val external = AirLinkAccessibilityService.instance?.dispatchScroll(up = false) ?: false
                _commands.tryEmit(WorkspaceCommand.Scroll(0f, 380f * scrollMultiplier))
                detail = if (external) "In-app + Accessibility scroll down" else "In-app scroll down"
                true
            }
            AirActionType.NAV_SCROLL_LEFT -> {
                val external = AirLinkAccessibilityService.instance?.dispatchSwipe(AirLinkAccessibilityService.SwipeDirection.LEFT) ?: false
                _commands.tryEmit(WorkspaceCommand.Scroll(-340f * scrollMultiplier, 0f))
                detail = if (external) "In-app + Accessibility swipe left" else "In-app scroll left"
                true
            }
            AirActionType.NAV_SCROLL_RIGHT -> {
                val external = AirLinkAccessibilityService.instance?.dispatchSwipe(AirLinkAccessibilityService.SwipeDirection.RIGHT) ?: false
                _commands.tryEmit(WorkspaceCommand.Scroll(340f * scrollMultiplier, 0f))
                detail = if (external) "In-app + Accessibility swipe right" else "In-app scroll right"
                true
            }
            AirActionType.NAV_NEXT_PAGE -> {
                val external = AirLinkAccessibilityService.instance?.dispatchSwipe(AirLinkAccessibilityService.SwipeDirection.LEFT) ?: false
                _commands.tryEmit(WorkspaceCommand.PageMove(true))
                detail = if (external) "Next page + Accessibility swipe" else "Next page"
                true
            }
            AirActionType.NAV_PREVIOUS_PAGE -> {
                val external = AirLinkAccessibilityService.instance?.dispatchSwipe(AirLinkAccessibilityService.SwipeDirection.RIGHT) ?: false
                _commands.tryEmit(WorkspaceCommand.PageMove(false))
                detail = if (external) "Previous page + Accessibility swipe" else "Previous page"
                true
            }
            AirActionType.SCREEN_START_CAPTURE -> _commands.tryEmit(WorkspaceCommand.RequestScreenshot).also { detail = "MediaProjection workflow triggered" }
            AirActionType.SCREEN_PREVIEW -> _commands.tryEmit(WorkspaceCommand.PreviewLatestScreenshot).also { detail = "Open screenshot preview" }
            AirActionType.SCREEN_SAVE_LATEST -> _commands.tryEmit(WorkspaceCommand.SaveLatestScreenshot).also { detail = "Save latest screenshot" }
            AirActionType.SCREEN_SHARE_LATEST -> _commands.tryEmit(WorkspaceCommand.ShareLatestScreenshot).also { detail = "Share latest screenshot" }
            AirActionType.SCREEN_CANCEL_CAPTURE -> _commands.tryEmit(WorkspaceCommand.CancelScreenshot).also { detail = "Cancel screenshot" }
            AirActionType.TRANSFER_GRAB_CONTENT -> _commands.tryEmit(WorkspaceCommand.GrabTransferContent).also { detail = "Content staged for Air Transfer" }
            AirActionType.TRANSFER_SELECT_RECEIVER -> _commands.tryEmit(WorkspaceCommand.SelectTransferReceiver).also { detail = "Select receiver" }
            AirActionType.TRANSFER_START -> _commands.tryEmit(WorkspaceCommand.StartTransfer).also { detail = "Start Air Transfer" }
            AirActionType.TRANSFER_PAUSE -> _commands.tryEmit(WorkspaceCommand.PauseTransfer).also { detail = "Pause Air Transfer" }
            AirActionType.TRANSFER_RESUME -> _commands.tryEmit(WorkspaceCommand.ResumeTransfer).also { detail = "Resume Air Transfer" }
            AirActionType.TRANSFER_CANCEL -> _commands.tryEmit(WorkspaceCommand.CancelTransfer).also { detail = "Cancel Air Transfer" }
            AirActionType.POINTER_MOVE -> true
            AirActionType.POINTER_CLICK -> {
                val external = AirLinkAccessibilityService.instance?.dispatchTap(pointerX, pointerY) ?: false
                val emitted = _commands.tryEmit(WorkspaceCommand.PointerClick(pointerX, pointerY))
                detail = if (external) {
                    "Tap + Accessibility @ (${"%.2f".format(pointerX)}, ${"%.2f".format(pointerY)})"
                } else {
                    "Click @ (${"%.2f".format(pointerX)}, ${"%.2f".format(pointerY)})"
                }
                emitted || external
            }
            AirActionType.POINTER_LONG_PRESS -> {
                val external = AirLinkAccessibilityService.instance?.dispatchLongPress(pointerX, pointerY) ?: false
                val emitted = _commands.tryEmit(WorkspaceCommand.PointerLongPress(pointerX, pointerY))
                detail = if (external) "Long press + Accessibility" else "Long press"
                emitted || external
            }
            AirActionType.POINTER_DRAG_DROP -> {
                val start = lastDragStart ?: (pointerX to pointerY)
                lastDragStart = pointerX to pointerY
                val external = AirLinkAccessibilityService.instance?.dispatchDrag(
                    start.first,
                    start.second,
                    pointerX,
                    pointerY
                ) ?: false
                val emitted = _commands.tryEmit(WorkspaceCommand.PointerDrag(pointerX, pointerY))
                detail = if (external) "Drag & drop + Accessibility" else "Drag & drop"
                emitted || external
            }
            AirActionType.CUSTOM_LAUNCH_APP -> launchPackage(invocation.rule.customPackageName).also {
                detail = if (it) "Launched ${invocation.rule.customPackageName}" else "Package unavailable"
            }
            AirActionType.CUSTOM_INTERNAL_COMMAND -> {
                _commands.tryEmit(WorkspaceCommand.MediaStateChanged("Command: ${invocation.rule.customCommand}"))
                detail = invocation.rule.customCommand.ifBlank { "Internal command" }
                true
            }
            AirActionType.CUSTOM_MULTI_SEQUENCE -> {
                val rawSteps = invocation.rule.customCommand
                    .split(',', ';', '|')
                    .mapNotNull { token ->
                        runCatching { AirActionType.valueOf(token.trim().uppercase()) }.getOrNull()
                    }
                    .filter { it != AirActionType.NONE && it != AirActionType.CUSTOM_MULTI_SEQUENCE }
                if (rawSteps.isEmpty()) {
                    _commands.tryEmit(WorkspaceCommand.MediaStateChanged("Multi-action sequence empty"))
                    detail = "No sequence actions configured"
                    false
                } else {
                    var allOk = true
                    for (stepAction in rawSteps) {
                        val stepInvocation = invocation.copy(action = stepAction)
                        val stepOk = dispatch(stepInvocation, profileName, pointerX, pointerY, scrollMultiplier)
                        allOk = allOk && stepOk
                        delay(120L)
                    }
                    detail = "Multi-sequence (${rawSteps.joinToString(" -> ") { it.name }})"
                    allOk
                }
            }
        }

        if (action != AirActionType.POINTER_MOVE) {
            actionLogDao.insert(
                ActionLogEntity(
                    gesture = invocation.gesture.name,
                    action = action.name,
                    profileName = profileName,
                    detail = detail,
                    succeeded = ok
                )
            )
        }
        return ok
    }

    suspend fun dispatchSequence(
        actions: List<AirActionType>,
        profileName: String,
        parameter: String = "",
        pointerX: Float = 0.5f,
        pointerY: Float = 0.5f,
        scrollMultiplier: Float = 1.0f
    ): Boolean {
        if (actions.isEmpty()) return false
        var anyOk = false
        for (action in actions) {
            if (action == AirActionType.NONE) continue
            val syntheticRule = com.example.airlinkx.core.domain.GestureRuleConfig(
                gesture = GestureType.NONE,
                primaryAction = action,
                customPackageName = parameter,
                customCommand = parameter
            )
            val invocation = ResolvedActionInvocation(
                rule = syntheticRule,
                action = action,
                gesture = GestureType.NONE,
                requiresConfirmation = false
            )
            val ok = dispatch(invocation, profileName, pointerX, pointerY, scrollMultiplier)
            if (ok) anyOk = true
            delay(100L)
        }
        return anyOk
    }

    suspend fun logManualEvent(gesture: GestureType, action: AirActionType, profileName: String, detail: String, succeeded: Boolean) {
        actionLogDao.insert(
            ActionLogEntity(
                gesture = gesture.name,
                action = action.name,
                profileName = profileName,
                detail = detail,
                succeeded = succeeded
            )
        )
    }

    suspend fun dispatchUnifiedVoiceCommand(
        action: AirActionType,
        command: WorkspaceCommand?,
        detail: String,
        succeeded: Boolean = true
    ) {
        val emitted = if (command != null) _commands.tryEmit(command) else true
        actionLogDao.insert(
            ActionLogEntity(
                gesture = "VOICE_LINO",
                action = action.name,
                profileName = "LINO Voice",
                detail = detail,
                succeeded = succeeded && emitted
            )
        )
    }

    private fun sendMediaKey(keyCode: Int, label: String): Boolean {
        val am = audioManager ?: return false
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        _commands.tryEmit(WorkspaceCommand.MediaStateChanged(label))
        return true
    }

    private fun adjustVolume(direction: Int): Boolean {
        val am = audioManager ?: return false
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        _commands.tryEmit(
            WorkspaceCommand.MediaStateChanged(if (direction == AudioManager.ADJUST_RAISE) "Volume Up" else "Volume Down")
        )
        return true
    }

    private fun launchPackage(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
