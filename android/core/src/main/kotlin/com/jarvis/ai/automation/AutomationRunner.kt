package com.jarvis.ai.automation

import com.jarvis.ai.ai.executor.Executor
import com.jarvis.ai.ai.executor.StepStatus
import com.jarvis.ai.ai.planner.Plan
import com.jarvis.ai.ai.planner.PlanResult
import com.jarvis.ai.ai.planner.PlanStep
import com.jarvis.ai.ai.planner.Replanner
import com.jarvis.ai.ai.tools.ToolRegistry
import com.jarvis.ai.core.common.TimeSource
import com.jarvis.ai.core.permissions.PermissionChecker
import com.jarvis.ai.core.security.AuditLog
import com.jarvis.ai.core.security.ConfirmationDecision
import com.jarvis.ai.core.security.ConfirmationRequester
import com.jarvis.ai.core.security.Risk
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Runs automations through the normal [Executor], with three safeguards that do not depend on the stored data being honest:
 *  - the registry it runs against holds only allow-listed tools that are LOW risk right now;
 *  - the confirmation gate always answers "denied", so nothing that asks for approval can run unattended, and nothing is approved for the person;
 *  - a failing step is reported as failed, never retried through another plan (there is no replanner).
 */
class AutomationRunner(
    private val store: AutomationStore,
    private val fullRegistry: ToolRegistry,
    permissions: PermissionChecker,
    auditLog: AuditLog,
    private val time: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val registry = ToolRegistry(
        fullRegistry.all().filter { it.spec.name in AutomationRules.ALLOWED_TOOLS && it.spec.risk == Risk.LOW },
    )

    private val executor = Executor(
        registry = registry,
        permissions = permissions,
        gate = ConfirmationRequester { _, _, _, _ -> ConfirmationDecision.Denied },
        auditLog = auditLog,
        replanner = Replanner { _, _, _, _ -> PlanResult.Failed("Automations never replan.") },
        time = time,
        maxReplans = 0,
    )

    data class Outcome(val automationId: String, val name: String, val ok: Boolean, val summary: String)

    /**
     * Runs every automation that is due, each on its own: one that fails or is cut off never stops the others. Each occurrence is claimed and saved
     * before it runs ([AutomationStore.claim]), so the same occurrence cannot run twice, and it is never run again after being interrupted.
     */
    suspend fun runDue(): List<Outcome> {
        val outcomes = ArrayList<Outcome>()
        for (automation in store.due(time.nowMs())) {
            if (!store.claim(automation.id, zone())) continue
            outcomes += run(automation)
        }
        return outcomes
    }

    /** "Run now" from the person. Runs the same restricted way and does not move the schedule. */
    suspend fun runNow(id: String): Outcome? {
        val automation = store.automations.value.firstOrNull { it.id == id } ?: return null
        if (!store.claim(id, zone(), scheduled = false)) return Outcome(id, automation.name, false, "It is already running.")
        return run(automation)
    }

    private var lastFrontPackage: String? = null
    private var lastCharging: Boolean? = null
    private var lastBatteryLevel: Int? = null
    private val lastEventRunMs = HashMap<String, Long>()

    /** An app came to the front (accessibility window change). Fires only on entering an app, not on every window inside it. */
    suspend fun onAppOpened(packageName: String): List<Outcome> {
        if (packageName == lastFrontPackage) return emptyList()
        lastFrontPackage = packageName
        return runMatching { it is AutoTrigger.AppOpened && it.packageName == packageName }
    }

    /** A notification was posted by [packageName]. */
    suspend fun onNotificationPosted(packageName: String): List<Outcome> =
        runMatching { it is AutoTrigger.NotificationReceived && it.packageName == packageName }

    /**
     * Charging started or stopped. Edge-triggered: repeated readings of the same state do nothing.
     * The first reading only seeds the state: the sticky power broadcast at process start must not
     * fire a "charging started" automation just because the app process (re)started while plugged in.
     */
    suspend fun onChargingChanged(charging: Boolean): List<Outcome> {
        val previous = lastCharging
        lastCharging = charging
        if (previous == null || previous == charging) return emptyList()
        return runMatching { it is AutoTrigger.ChargingChanged && it.charging == charging }
    }

    /**
     * The battery level changed to [percent]. Fires once when it crosses below a threshold.
     * The first reading only seeds the level (the sticky battery broadcast at process start carries the
     * current level), so opening the app with an already-low battery does not fire the automation.
     */
    suspend fun onBatteryLevel(percent: Int): List<Outcome> {
        val previous = lastBatteryLevel
        lastBatteryLevel = percent
        if (previous == null) return emptyList()
        return runMatching { it is AutoTrigger.BatteryBelow && percent < it.percent && previous >= it.percent }
    }

    private suspend fun runMatching(match: (AutoTrigger) -> Boolean): List<Outcome> {
        val outcomes = ArrayList<Outcome>()
        for (automation in store.automations.value) {
            if (!automation.enabled || !match(automation.trigger)) continue
            val now = time.nowMs()
            val lastRun = lastEventRunMs[automation.id]
            if (lastRun != null && now - lastRun < EVENT_COOLDOWN_MS) continue
            if (!store.claim(automation.id, zone(), scheduled = false)) continue
            lastEventRunMs[automation.id] = now
            outcomes += run(automation)
        }
        return outcomes
    }

    /** Runs an automation that has already been claimed, and always records how it ended. */
    private suspend fun run(automation: Automation): Outcome {
        val outcome = try {
            execute(automation)
        } catch (e: CancellationException) {
            // The wake-up ran out of time or the app is closing. The result is written even so, as "interrupted": the actions may or may not
            // have happened, which is different from a failure, and they are not run again.
            withContext(NonCancellable) { store.finishRun(automation.id, ok = false, summary = AutomationStore.INTERRUPTED_NOTE, interrupted = true) }
            throw e
        } catch (e: Exception) {
            Outcome(automation.id, automation.name, false, "Failed unexpectedly (${e.javaClass.simpleName}).")
        }
        store.finishRun(automation.id, outcome.ok, outcome.summary)
        return outcome
    }

    private suspend fun execute(automation: Automation): Outcome {
        val problems = AutomationRules.validate(automation.name, automation.trigger, automation.actions, fullRegistry)
        if (problems.isNotEmpty()) {
            // The stored automation no longer passes today's rules (a tool changed risk, for example): nothing runs.
            return Outcome(automation.id, automation.name, false, "Not run: ${problems.first()}")
        }
        val plan = Plan(
            goal = automation.name,
            steps = automation.actions.mapIndexed { i, a -> PlanStep(i + 1, a.tool, a.tool, a.parameters, critical = false) },
        )
        val report = executor.execute(plan)
        val failed = report.outcomes.filter { it.status != StepStatus.SUCCEEDED }
        val ok = failed.isEmpty() && report.outcomes.size == automation.actions.size
        return Outcome(automation.id, automation.name, ok, if (ok) "Ran ${report.outcomes.size} action(s)." else failed.firstOrNull()?.message ?: "Nothing ran.")
    }

    companion object {
        /** Minimum gap between two event-triggered runs of the same automation (notification updates re-post often). */
        const val EVENT_COOLDOWN_MS = 60_000L
    }
}
