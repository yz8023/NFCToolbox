package com.zeroui.kit.theme

/** Runtime identity of the UI engine, for integrations to verify against. */
object KitVersion {
    /** Kit release; bumps with every published NEW-UI release. */
    const val VERSION: String = "2.0.1"

    /** Lowest wiring contract this kit expects from a host app (see docs/UI-INTEGRATION.md). */
    const val MIN_HOST_CONTRACT: Int = 1
}
