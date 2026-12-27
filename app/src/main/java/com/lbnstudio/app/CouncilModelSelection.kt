package com.lbnstudio.app

import android.content.Context

data class CouncilModelAssignment(val fidelityModelId: String, val criticalModelId: String)

internal fun validateCouncilModelAssignment(
    models: List<CouncilModelEntry>,
    assignment: CouncilModelAssignment
): CouncilModelAssignment {
    val ids = models.map { it.id }.toSet()
    require(assignment.fidelityModelId in ids && assignment.criticalModelId in ids) {
        "Both assigned council models must still be installed."
    }
    require(assignment.fidelityModelId != assignment.criticalModelId) {
        "The two council roles must use different model files."
    }
    return assignment
}

/**
 * Persists explicit reviewer-role choices and freezes a pair per session.
 * Failed/paused sessions keep their original pair so checkpoints can never be
 * silently resumed with a different model.
 */
class CouncilModelSelection(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "lbn_council_model_selection", Context.MODE_PRIVATE
    )

    fun current(models: List<CouncilModelEntry>): CouncilModelAssignment? {
        if (models.size < 2) return null
        val byId = models.associateBy { it.id }
        val savedFidelity = preferences.getString(KEY_FIDELITY, null)
        val savedCritical = preferences.getString(KEY_CRITICAL, null)
        if (savedFidelity != null && savedCritical != null) {
            try {
                return validateCouncilModelAssignment(
                    models, CouncilModelAssignment(savedFidelity, savedCritical)
                )
            } catch (_: IllegalArgumentException) {
                // Stale global preferences fall back to a valid deterministic pair.
            }
        }
        return CouncilModelAssignment(models[0].id, models[1].id)
    }

    fun setCurrent(
        models: List<CouncilModelEntry>,
        fidelityModelId: String,
        criticalModelId: String
    ) {
        validateCouncilModelAssignment(
            models, CouncilModelAssignment(fidelityModelId, criticalModelId)
        )
        preferences.edit()
            .putString(KEY_FIDELITY, fidelityModelId)
            .putString(KEY_CRITICAL, criticalModelId)
            .apply()
    }

    fun assignmentForSession(
        sessionId: Long,
        models: List<CouncilModelEntry>,
        freshRun: Boolean
    ): CouncilModelAssignment {
        require(sessionId > 0L)
        val fidelityKey = "session_${sessionId}_fidelity"
        val criticalKey = "session_${sessionId}_critical"
        val savedFidelity = preferences.getString(fidelityKey, null)
        val savedCritical = preferences.getString(criticalKey, null)

        val assignment = if (!freshRun && savedFidelity != null && savedCritical != null) {
            try {
                validateCouncilModelAssignment(
                    models, CouncilModelAssignment(savedFidelity, savedCritical)
                )
            } catch (error: IllegalArgumentException) {
                throw IllegalStateException(
                    "The models assigned to this interrupted council are no longer available. Restore those model files before resuming, or start a fresh council.",
                    error
                )
            }
        } else {
            current(models) ?: throw IllegalStateException(
                "Install at least two different local models before running the council."
            )
        }

        preferences.edit()
            .putString(fidelityKey, assignment.fidelityModelId)
            .putString(criticalKey, assignment.criticalModelId)
            .apply()
        return assignment
    }

    companion object {
        private const val KEY_FIDELITY = "fidelity_model_id"
        private const val KEY_CRITICAL = "critical_model_id"
    }
}
