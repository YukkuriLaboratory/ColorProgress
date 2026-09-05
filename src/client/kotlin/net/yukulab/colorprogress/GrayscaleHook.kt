package net.yukulab.colorprogress

/**
 * Attachment point for grayscale rendering integration.
 *
 * B1 research item: the Iris grayscale shader integration attaches here — when the
 * unlock state changes, the shader configuration must be updated so only the
 * still-locked colors render in grayscale.
 *
 * Subscribed to [ClientUnlockState] listeners via ColorProgressClient.
 */
object GrayscaleHook {
    fun onUnlockStateChanged(mask: Int) {
    }
}
