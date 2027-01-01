package dev.huecoder.md3agent.feature.recap

import androidx.annotation.StringRes
import dev.huecoder.md3agent.R
import dev.huecoder.md3agent.data.recap.RecapKind

@get:StringRes
val RecapKind.title: Int
    get() = when (this) {
        RecapKind.NIGHT_OWL -> R.string.recap_kind_night_owl
        RecapKind.EARLY_BIRD -> R.string.recap_kind_early_bird
        RecapKind.BUILDER -> R.string.recap_kind_builder
        RecapKind.RESEARCHER -> R.string.recap_kind_researcher
        RecapKind.COMMANDER -> R.string.recap_kind_commander
        RecapKind.PLANNER -> R.string.recap_kind_planner
        RecapKind.THINKER -> R.string.recap_kind_thinker
    }

@get:StringRes
val RecapKind.about: Int
    get() = when (this) {
        RecapKind.NIGHT_OWL -> R.string.recap_kind_night_owl_about
        RecapKind.EARLY_BIRD -> R.string.recap_kind_early_bird_about
        RecapKind.BUILDER -> R.string.recap_kind_builder_about
        RecapKind.RESEARCHER -> R.string.recap_kind_researcher_about
        RecapKind.COMMANDER -> R.string.recap_kind_commander_about
        RecapKind.PLANNER -> R.string.recap_kind_planner_about
        RecapKind.THINKER -> R.string.recap_kind_thinker_about
    }
