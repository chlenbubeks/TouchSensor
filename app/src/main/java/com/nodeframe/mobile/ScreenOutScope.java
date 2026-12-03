package com.nodeframe.mobile;

/**
 * Main-thread evidence for allowing a touch-through layer over a captured app.
 * Frame dimensions cannot identify whether the picker shared a window or a whole display.
 */
final class ScreenOutScope {
    private final boolean appOnlyPicker;
    private boolean selectionConfirmed;
    private boolean previouslyVisible;
    private boolean contentVisible;
    private boolean hiddenWhileInteractive;
    private boolean editorForeground;

    ScreenOutScope(boolean appOnlyPicker) {
        this.appOnlyPicker = appOnlyPicker;
        selectionConfirmed = appOnlyPicker;
    }

    void onVisibilityChanged(boolean visible, boolean displayOnAndUnlocked) {
        if (!displayOnAndUnlocked) {
            invalidateInteraction();
            return;
        }
        contentVisible = visible;
        hiddenWhileInteractive = !visible && previouslyVisible;
        if (visible) previouslyVisible = true;
        confirmSelectionIfHidden();
    }

    void setEditorForeground(boolean foreground, boolean displayOnAndUnlocked) {
        editorForeground = foreground;
        if (!displayOnAndUnlocked) {
            invalidateInteraction();
            return;
        }
        confirmSelectionIfHidden();
    }

    private void confirmSelectionIfHidden() {
        if (hiddenWhileInteractive && editorForeground) selectionConfirmed = true;
    }

    private void invalidateInteraction() {
        selectionConfirmed = appOnlyPicker;
        previouslyVisible = false;
        contentVisible = false;
        hiddenWhileInteractive = false;
        editorForeground = false;
    }

    boolean isSelectionConfirmed() {
        return selectionConfirmed;
    }

    boolean canShowOverlay(boolean displayOnAndUnlocked) {
        if (!displayOnAndUnlocked) {
            invalidateInteraction();
            return false;
        }
        return selectionConfirmed && contentVisible;
    }
}
