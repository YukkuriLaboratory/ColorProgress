package net.yukulab.colorprogress

import kotlinx.coroutines.CoroutineDispatcher
import net.minecraft.resources.Identifier
import kotlin.coroutines.CoroutineContext

internal const val MOD_ID = "colorprogress"

internal const val MOD_NAME = "ColorProgress"

internal val modDispatcher: CoroutineContext
    get() = ColorProgress.modDispatcher

internal val serverDispatcher: CoroutineDispatcher
    get() = ColorProgress.serverDispatcher

internal fun id(path: String) = Identifier.fromNamespaceAndPath(MOD_ID, path)
