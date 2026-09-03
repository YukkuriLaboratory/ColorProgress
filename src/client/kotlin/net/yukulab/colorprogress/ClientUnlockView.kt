package net.yukulab.colorprogress

import net.yukulab.colorprogress.restriction.SidedUnlockView
import net.yukulab.colorprogress.restriction.UnlockStateView

object ClientUnlockView {
    fun install() {
        SidedUnlockView.clientView = UnlockStateView(ClientUnlockState::isUnlocked)
    }
}
