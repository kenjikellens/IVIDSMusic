package com.kenjigames.ividsmusic.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Object-oriented contract for contextual IVIDS Music subpages capable of rendering seamlessly
 * inside both Desktop's floating right sidebar card (`isSidebar = true`) and full-screen routes (`isSidebar = false`).
 */
interface IvidsSubpage {

    /**
     * Renders this page's Compose UI adapted for either sidebar preview mode or full-screen presentation.
     */
    @Composable
    fun Render(isSidebar: Boolean, modifier: Modifier)
}
