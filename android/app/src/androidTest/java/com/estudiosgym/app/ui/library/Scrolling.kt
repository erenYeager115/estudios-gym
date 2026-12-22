package com.estudiosgym.app.ui.library

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Cómo se desplazan las pruebas de la biblioteca: [nodes] son los de la ventana activa (con una hoja abierta, los suyos). */

internal fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

/** Baja el desplazable más alto que se ve: la página o la hoja, y no una tira pequeña. */
internal fun scrollForward(nodes: List<AccessibilityNodeInfo>): Boolean =
    nodes.filter { it.isScrollable && it.isVisibleToUser }.maxByOrNull { bounds(it).height() }
        ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true

/** Lo que se ve y dónde: si no cambia al desplazar, no se ha movido. */
private fun snapshot(nodes: List<AccessibilityNodeInfo>): List<String> =
    nodes.filter { it.isVisibleToUser }.mapNotNull { node ->
        (node.text ?: node.contentDescription)?.let { "$it@${bounds(node).top}" }
    }

/** Baja hasta que [find] dé con algo; se rinde cuando deja de moverse, no por reloj (hay máquinas lentas). */
internal fun scrollUntil(
    nodes: () -> List<AccessibilityNodeInfo>,
    find: () -> AccessibilityNodeInfo?,
): AccessibilityNodeInfo? {
    val limit = System.currentTimeMillis() + 120_000
    var target = find()
    var before = emptyList<String>()
    var stuck = 0
    while (target == null && stuck < 15 && System.currentTimeMillis() < limit) {
        scrollForward(nodes())
        Thread.sleep(300)
        target = find()
        val now = snapshot(nodes())
        stuck = if (now == before) stuck + 1 else 0
        before = now
    }
    return target
}
