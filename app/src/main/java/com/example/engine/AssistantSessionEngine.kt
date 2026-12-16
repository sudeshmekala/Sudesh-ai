package com.example.engine

import com.example.control.ActionExecutionResult
import com.example.control.DeviceController
import com.example.data.ActionLogDao
import com.example.data.ActionLogEntity
import com.example.model.ActionSpeed
import com.example.model.AssistantModelClient
import com.example.model.AssistantToolType
import com.example.model.ModelPlanResult
import com.example.model.PlannedToolStep
import com.example.model.SafetyCategory
import com.example.model.ScreenObservation
import com.example.safety.SafetyDecision
import com.example.safety.SafetyPolicyGuard
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val MAX_STEPS_PER_SESSION = 12

sealed interface AssistantSessionState {
    data object Idle : AssistantSessionState

    data class Observing(val goal: String, val stepNumber: Int) : AssistantSessionState

    data class Planning(val goal: String, val stepNumber: Int) : AssistantSessionState

    data class Executing(
        val goal: String,
        val stepNumber: Int,
        val step: PlannedToolStep,
    ) : AssistantSessionState

    data class AwaitingConfirmation(
        val goal: String,
        val stepNumber: Int,
        val step: PlannedToolStep,
        val category: SafetyCategory,
        val prompt: String,
        val modelUsed: String,
        val isLiveSession: Boolean,
    ) : AssistantSessionState

    data class StepPlanned(
        val goal: String,
        val stepNumber: Int,
        val step: PlannedToolStep,
        val modelUsed: String,
        val actionSpeed: ActionSpeed,
        val note: String,
    ) : AssistantSessionState

    data class BlockedBySafety(
        val goal: String,
        val reason: String,
    ) : AssistantSessionState

    data class Stopped(val reason: String) : AssistantSessionState

    data class Error(val message: String) : AssistantSessionState
}

class AssistantSessionEngine(
    private val modelClient: AssistantModelClient,
    private val safetyGuard: SafetyPolicyGuard,
    private val actionLogDao: ActionLogDao,
    private val deviceController: DeviceController? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val _sessionState = MutableStateFlow<AssistantSessionState>(AssistantSessionState.Idle)
    val sessionState: StateFlow<AssistantSessionState> = _sessionState.asStateFlow()

    private var currentSessionId: String = UUID.randomUUID().toString()
    private var stepCounter: Int = 0
    private val recentSteps = mutableListOf<String>()
    private var activeCustomInstructions: String = ""
    private var activePreferTeachMode: Boolean = false
    private var activeActionSpeed: ActionSpeed = ActionSpeed.NORMAL
    private var lastObservationWidth: Int = 1200
    private var lastObservationHeight: Int = 2000

    suspend fun runTypedCommand(
        goal: String,
        customInstructions: String,
        preferTeachMode: Boolean,
        actionSpeed: ActionSpeed,
        observation: ScreenObservation,
    ) {
        val trimmedGoal = goal.trim()
        if (trimmedGoal.isEmpty()) {
            _sessionState.value =
                AssistantSessionState.Error("Please enter a command or question first.")
            return
        }

        beginNewSession(customInstructions, preferTeachMode, actionSpeed)
        lastObservationWidth = observation.screenWidthPx
        lastObservationHeight = observation.screenHeightPx
        runSingleStep(
            goal = trimmedGoal,
            observation = observation,
            executeOnDevice = false,
            isLiveSession = false,
        )
    }

    suspend fun runLiveSession(
        goal: String,
        customInstructions: String,
        preferTeachMode: Boolean,
        actionSpeed: ActionSpeed,
    ) {
        val trimmedGoal = goal.trim()
        if (trimmedGoal.isEmpty()) {
            _sessionState.value =
                AssistantSessionState.Error("Please enter a command or question first.")
            return
        }
        val controller = deviceController
        if (controller == null) {
            _sessionState.value =
                AssistantSessionState.Error("Device controller is unavailable.")
            return
        }

        beginNewSession(customInstructions, preferTeachMode, actionSpeed)
        continueLiveLoop(goal = trimmedGoal, controller = controller)
    }

    private suspend fun continueLiveLoop(goal: String, controller: DeviceController) {
        try {
            if (!activePreferTeachMode && stepCounter == 1) {
                val fastStep = controller.tryFastDirectStep(goal)
                if (fastStep != null) {
                    recentSteps.add("${fastStep.tool.wireName}: ${fastStep.summary}")
                    val shouldContinue =
                        handlePlannedStep(
                            goal = goal,
                            stepNumber = stepCounter,
                            step = fastStep,
                            modelUsed = "instant-local",
                            observation = ScreenObservation(),
                            executeOnDevice = true,
                            isLiveSession = true,
                        )
                    if (!shouldContinue || isSingleIntentLaunchOrNavGoal(goal)) {
                        return
                    }
                    stepCounter += 1
                    delay(maxOf(activeActionSpeed.stepDelayMs, 650L))
                }
            }

            while (stepCounter <= MAX_STEPS_PER_SESSION) {
                currentCoroutineContext().ensureActive()
                _sessionState.value = AssistantSessionState.Observing(goal, stepCounter)
                val observation = controller.captureCurrentObservation()
                lastObservationWidth = observation.screenWidthPx
                lastObservationHeight = observation.screenHeightPx

                val shouldContinue =
                    runSingleStep(
                        goal = goal,
                        observation = observation,
                        executeOnDevice = true,
                        isLiveSession = true,
                    )
                if (!shouldContinue) return

                val lastState = _sessionState.value as? AssistantSessionState.StepPlanned
                if (lastState != null &&
                    lastState.step.tool == AssistantToolType.OPEN_APP &&
                    isSingleIntentLaunchOrNavGoal(goal)
                ) {
                    return
                }

                stepCounter += 1
                val stepPause =
                    if (lastState?.step?.tool == AssistantToolType.OPEN_APP) {
                        maxOf(activeActionSpeed.stepDelayMs, 650L)
                    } else {
                        activeActionSpeed.stepDelayMs
                    }
                delay(stepPause)
            }

            logAction(
                goal = goal,
                stepNumber = stepCounter,
                toolName = "max_steps",
                targetSummary = "Safety Limit",
                safetyStatus = "LIMIT_REACHED",
                executionStatus = "Stopped",
                details = "Stopped after $MAX_STEPS_PER_SESSION steps for safety.",
            )
            _sessionState.value =
                AssistantSessionState.Stopped(
                    "Paused after $MAX_STEPS_PER_SESSION steps. Send a follow-up command to continue."
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _sessionState.value =
                AssistantSessionState.Error(e.localizedMessage ?: "Live control loop error.")
        }
    }

    private fun isSingleIntentLaunchOrNavGoal(goal: String): Boolean {
        val lower = goal.trim().lowercase().replace(Regex("[.!?]+$"), "").trim()
        val directSingles =
            setOf(
                "back",
                "go back",
                "navigate back",
                "home",
                "go home",
                "go to home",
                "home screen",
                "clear recent",
                "clear recents",
                "clear recent screen",
                "clear recent apps",
                "close all recent apps",
                "close recent apps",
                "close all apps",
                "recents",
                "recent",
                "recent apps",
                "recent screen",
                "open recents",
                "open recent apps",
                "open recent screen",
                "show recents",
                "notifications",
                "open notifications",
                "show notifications",
                "notification shade",
                "quick settings",
                "open quick settings",
                "show quick settings",
            )
        if (lower in directSingles) {
            return true
        }
        val compoundMarkers =
            listOf(
                " and ",
                " then ",
                " to ",
                " search ",
                " tap ",
                " click ",
                " type ",
                " ask ",
                " scroll ",
                " write ",
                " send ",
                " delete ",
                " message ",
            )
        if (compoundMarkers.any { it in lower }) return false
        if (
            Regex(
                "^(?:please\\s+)?(?:clear|close)(?:\\s+all)?\\s+recents?(?:\\s+apps?|\\s+screen)?\\s+(?:except|but|keep|keeping)\\s+.+$"
            ).matches(lower)
        ) {
            return true
        }
        return Regex("^(?:please\\s+)?(?:open|launch|start|run)\\s+.+").matches(lower)
    }

    /**
     * Returns true if the live multi-step loop should continue to another step.
     */
    private suspend fun runSingleStep(
        goal: String,
        observation: ScreenObservation,
        executeOnDevice: Boolean,
        isLiveSession: Boolean,
    ): Boolean {
        _sessionState.value = AssistantSessionState.Planning(goal = goal, stepNumber = stepCounter)

        return when (
            val result =
                modelClient.planNextStep(
                    goal = goal,
                    customInstructions = activeCustomInstructions,
                    preferTeachMode = activePreferTeachMode,
                    observation = observation,
                    recentSteps = recentSteps.toList(),
                )
        ) {
            is ModelPlanResult.Error -> {
                logAction(
                    goal = goal,
                    stepNumber = stepCounter,
                    toolName = "model_error",
                    targetSummary = "AI Planner",
                    safetyStatus = "N/A",
                    executionStatus = "Failed",
                    details = result.message,
                )
                _sessionState.value = AssistantSessionState.Error(result.message)
                false
            }

            is ModelPlanResult.Success -> {
                val step = result.step
                recentSteps.add("${step.tool.wireName}: ${step.summary}")
                handlePlannedStep(
                    goal = goal,
                    stepNumber = stepCounter,
                    step = step,
                    modelUsed = result.modelUsed,
                    observation = observation,
                    executeOnDevice = executeOnDevice,
                    isLiveSession = isLiveSession,
                )
            }
        }
    }

    private suspend fun handlePlannedStep(
        goal: String,
        stepNumber: Int,
        step: PlannedToolStep,
        modelUsed: String,
        observation: ScreenObservation,
        executeOnDevice: Boolean,
        isLiveSession: Boolean,
    ): Boolean {
        when (val decision = safetyGuard.evaluate(step, observation)) {
            is SafetyDecision.BlockPassword -> {
                logAction(
                    goal = goal,
                    stepNumber = stepNumber,
                    toolName = step.tool.wireName,
                    targetSummary = step.targetLabel,
                    safetyStatus = "BLOCKED_PASSWORD",
                    executionStatus = "Blocked",
                    details = decision.reason,
                )
                _sessionState.value = AssistantSessionState.BlockedBySafety(goal, decision.reason)
                return false
            }

            is SafetyDecision.RequireConfirmation -> {
                logAction(
                    goal = goal,
                    stepNumber = stepNumber,
                    toolName = step.tool.wireName,
                    targetSummary = step.targetLabel,
                    safetyStatus = "CONFIRM_${decision.category.name}",
                    executionStatus = "Awaiting User Confirmation",
                    details = decision.prompt,
                )
                _sessionState.value =
                    AssistantSessionState.AwaitingConfirmation(
                        goal = goal,
                        stepNumber = stepNumber,
                        step = step,
                        category = decision.category,
                        prompt = decision.prompt,
                        modelUsed = modelUsed,
                        isLiveSession = isLiveSession,
                    )
                return false
            }

            is SafetyDecision.Allow -> {
                val isTerminal =
                    step.tool == AssistantToolType.HIGHLIGHT_TEACH ||
                        step.tool == AssistantToolType.DONE ||
                        step.tool == AssistantToolType.CANNOT_COMPLETE

                if (!executeOnDevice || isTerminal) {
                    val statusLabel =
                        when (step.tool) {
                            AssistantToolType.HIGHLIGHT_TEACH -> "Teach Preview Ready"
                            AssistantToolType.DONE -> "Completed"
                            AssistantToolType.CANNOT_COMPLETE -> "Needs Screen Context"
                            else -> "Planned (Preview Mode)"
                        }
                    logAction(
                        goal = goal,
                        stepNumber = stepNumber,
                        toolName = step.tool.wireName,
                        targetSummary = step.targetLabel,
                        safetyStatus = "SAFE",
                        executionStatus = statusLabel,
                        details = step.summary,
                    )
                    _sessionState.value =
                        AssistantSessionState.StepPlanned(
                            goal = goal,
                            stepNumber = stepNumber,
                            step = step,
                            modelUsed = modelUsed,
                            actionSpeed = activeActionSpeed,
                            note = stageNoteForStep(step, activeActionSpeed, executeOnDevice),
                        )
                    return false
                }

                return executeStepOnDevice(goal, stepNumber, step, modelUsed, safetyStatus = "SAFE")
            }
        }
    }

    private suspend fun executeStepOnDevice(
        goal: String,
        stepNumber: Int,
        step: PlannedToolStep,
        modelUsed: String,
        safetyStatus: String,
    ): Boolean {
        val controller =
            deviceController
                ?: run {
                    _sessionState.value =
                        AssistantSessionState.Error("Device controller unavailable.")
                    return false
                }

        _sessionState.value = AssistantSessionState.Executing(goal, stepNumber, step)
        return when (
            val execResult =
                controller.executeStep(step, lastObservationWidth, lastObservationHeight)
        ) {
            is ActionExecutionResult.Success -> {
                logAction(
                    goal = goal,
                    stepNumber = stepNumber,
                    toolName = step.tool.wireName,
                    targetSummary = step.targetLabel,
                    safetyStatus = safetyStatus,
                    executionStatus = "Executed",
                    details = execResult.message,
                )
                _sessionState.value =
                    AssistantSessionState.StepPlanned(
                        goal = goal,
                        stepNumber = stepNumber,
                        step = step,
                        modelUsed = modelUsed,
                        actionSpeed = activeActionSpeed,
                        note = "Executed: ${execResult.message}",
                    )
                true
            }

            is ActionExecutionResult.PasswordFieldBlocked -> {
                logAction(
                    goal = goal,
                    stepNumber = stepNumber,
                    toolName = step.tool.wireName,
                    targetSummary = step.targetLabel,
                    safetyStatus = "BLOCKED_PASSWORD",
                    executionStatus = "Blocked",
                    details = execResult.reason,
                )
                _sessionState.value = AssistantSessionState.BlockedBySafety(goal, execResult.reason)
                false
            }

            is ActionExecutionResult.Failed -> {
                logAction(
                    goal = goal,
                    stepNumber = stepNumber,
                    toolName = step.tool.wireName,
                    targetSummary = step.targetLabel,
                    safetyStatus = safetyStatus,
                    executionStatus = "Execution Failed",
                    details = execResult.reason,
                )
                _sessionState.value = AssistantSessionState.Error(execResult.reason)
                false
            }
        }
    }

    suspend fun approvePendingConfirmation(actionSpeed: ActionSpeed) {
        val pending = _sessionState.value as? AssistantSessionState.AwaitingConfirmation ?: return
        activeActionSpeed = actionSpeed
        val approvalStatus = "USER_APPROVED_${pending.category.name}"

        if (pending.isLiveSession && deviceController != null) {
            val shouldContinue =
                executeStepOnDevice(
                    goal = pending.goal,
                    stepNumber = pending.stepNumber,
                    step = pending.step,
                    modelUsed = pending.modelUsed,
                    safetyStatus = approvalStatus,
                )
            if (shouldContinue) {
                stepCounter += 1
                delay(activeActionSpeed.stepDelayMs)
                continueLiveLoop(pending.goal, deviceController)
            }
        } else {
            logAction(
                goal = pending.goal,
                stepNumber = pending.stepNumber,
                toolName = pending.step.tool.wireName,
                targetSummary = pending.step.targetLabel,
                safetyStatus = approvalStatus,
                executionStatus = "Approved (Preview Mode)",
                details = "User approved sensitive step: ${pending.step.summary}",
            )
            _sessionState.value =
                AssistantSessionState.StepPlanned(
                    goal = pending.goal,
                    stepNumber = pending.stepNumber,
                    step = pending.step,
                    modelUsed = pending.modelUsed,
                    actionSpeed = actionSpeed,
                    note = "Approved by user (Preview mode — enable Accessibility to run live).",
                )
        }
    }

    suspend fun skipPendingConfirmation() {
        val pending = _sessionState.value as? AssistantSessionState.AwaitingConfirmation ?: return
        logAction(
            goal = pending.goal,
            stepNumber = pending.stepNumber,
            toolName = pending.step.tool.wireName,
            targetSummary = pending.step.targetLabel,
            safetyStatus = "USER_SKIPPED_${pending.category.name}",
            executionStatus = "Skipped",
            details = "User skipped step: ${pending.step.summary}",
        )
        _sessionState.value = AssistantSessionState.Stopped("Step skipped by user.")
    }

    suspend fun recordRedirect(reason: String = "Interrupted and redirected by user.") {
        val currentGoal =
            when (val s = _sessionState.value) {
                is AssistantSessionState.Observing -> s.goal
                is AssistantSessionState.Planning -> s.goal
                is AssistantSessionState.Executing -> s.goal
                is AssistantSessionState.AwaitingConfirmation -> s.goal
                is AssistantSessionState.StepPlanned -> s.goal
                else -> "Session"
            }
        logAction(
            goal = currentGoal,
            stepNumber = stepCounter,
            toolName = "redirect",
            targetSummary = "Interrupt / Redirect",
            safetyStatus = "USER_REDIRECT",
            executionStatus = "Redirected",
            details = reason,
        )
        _sessionState.value = AssistantSessionState.Stopped(reason)
    }

    suspend fun stopSession(reason: String = "Stopped by user.") {
        val currentGoal =
            when (val s = _sessionState.value) {
                is AssistantSessionState.Observing -> s.goal
                is AssistantSessionState.Planning -> s.goal
                is AssistantSessionState.Executing -> s.goal
                is AssistantSessionState.AwaitingConfirmation -> s.goal
                is AssistantSessionState.StepPlanned -> s.goal
                else -> "Session"
            }
        logAction(
            goal = currentGoal,
            stepNumber = stepCounter,
            toolName = "stop",
            targetSummary = "STOP Control",
            safetyStatus = "USER_STOP",
            executionStatus = "Stopped",
            details = reason,
        )
        _sessionState.value = AssistantSessionState.Stopped(reason)
    }

    private fun beginNewSession(
        customInstructions: String,
        preferTeachMode: Boolean,
        actionSpeed: ActionSpeed,
    ) {
        currentSessionId = UUID.randomUUID().toString()
        stepCounter = 1
        recentSteps.clear()
        activeCustomInstructions = customInstructions
        activePreferTeachMode = preferTeachMode
        activeActionSpeed = actionSpeed
    }

    private suspend fun logAction(
        goal: String,
        stepNumber: Int,
        toolName: String,
        targetSummary: String,
        safetyStatus: String,
        executionStatus: String,
        details: String,
    ) {
        actionLogDao.insert(
            ActionLogEntity(
                timestampMs = clock(),
                sessionId = currentSessionId,
                goal = goal,
                stepNumber = stepNumber,
                toolName = toolName,
                targetSummary = targetSummary,
                safetyStatus = safetyStatus,
                executionStatus = executionStatus,
                details = details,
            )
        )
    }

    private fun stageNoteForStep(
        step: PlannedToolStep,
        actionSpeed: ActionSpeed,
        executeOnDevice: Boolean,
    ): String =
        when (step.tool) {
            AssistantToolType.HIGHLIGHT_TEACH ->
                "Teach Mode guidance ready. Floating full-screen highlights unlock in Stage 4."
            AssistantToolType.DONE,
            AssistantToolType.CANNOT_COMPLETE -> step.reasoning.ifBlank { step.summary }
            else ->
                if (executeOnDevice) {
                    "Executed at ${actionSpeed.label} pace (${actionSpeed.stepDelayMs}ms)."
                } else {
                    "Preview planned at ${actionSpeed.label} pace. Enable Accessibility to run live."
                }
        }
}
