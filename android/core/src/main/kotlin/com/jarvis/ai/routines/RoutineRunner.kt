package com.jarvis.ai.routines

import com.jarvis.ai.ai.executor.Executor
import com.jarvis.ai.ai.executor.StepStatus
import com.jarvis.ai.ai.intent.NativeCommands
import com.jarvis.ai.ai.planner.Plan
import com.jarvis.ai.ai.planner.PlanResult
import com.jarvis.ai.ai.planner.Replanner
import com.jarvis.ai.ai.tools.ToolRegistry
import com.jarvis.ai.core.common.TimeSource
import com.jarvis.ai.core.permissions.PermissionChecker
import com.jarvis.ai.core.security.AuditLog
import com.jarvis.ai.core.security.ConfirmationDecision
import com.jarvis.ai.core.security.ConfirmationRequester
import java.time.Clock

/**
 * Runs a routine's steps the way the person typed them: each step is matched by [NativeCommands]
 * (the same strict matcher as the chat box) and run through the normal [Executor] over the full
 * registry — but with a deny-all confirmation gate, like automations, because a routine can be
 * started by the reminder automation with nobody watching. Steps that need approval (calls,
 * payments, sends) are refused and reported; nothing is ever approved on the person's behalf.
 * Only routines the person switched to "run the steps" get here (enforced by the tool).
 */
class RoutineRunner(
    registry: ToolRegistry,
    permissions: PermissionChecker,
    auditLog: AuditLog,
    time: TimeSource,
    private val clock: Clock,
) {
    private val executor = Executor(
        registry = registry,
        permissions = permissions,
        gate = ConfirmationRequester { _, _, _, _ -> ConfirmationDecision.Denied },
        auditLog = auditLog,
        replanner = Replanner { _, _, _, _ -> PlanResult.Failed("Routines never replan.") },
        time = time,
        maxReplans = 0,
    )

    /** One report line per step, in order. Never throws for a bad step: it is reported and the next step still runs. */
    suspend fun run(routine: Routine): List<String> {
        val lines = ArrayList<String>(routine.steps.size)
        routine.steps.forEachIndexed { index, step ->
            val n = index + 1
            when (val match = NativeCommands.match(step, clock)) {
                null -> lines += "$n. \"$step\" — not a command I can run"
                is NativeCommands.Match.Ask -> lines += "$n. \"$step\" — needs one more detail: ${match.question}"
                is NativeCommands.Match.Run -> {
                    val report = executor.execute(Plan(goal = routine.name, steps = match.steps))
                    val failed = report.outcomes.filter { it.status != StepStatus.SUCCEEDED }
                    lines += if (failed.isEmpty()) {
                        "$n. $step — done"
                    } else {
                        "$n. $step — did not run: ${failed.first().message}"
                    }
                }
            }
        }
        return lines
    }
}
