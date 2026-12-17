package com.handheld.reader;

import android.app.Dialog;
import android.app.Presentation;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import static android.view.KeyEvent.*;

/** The last touched display receives the handheld's keys, even during reading. */
final class ReaderPresentation extends Presentation {
    private final MainActivity owner;

    ReaderPresentation(MainActivity owner, Display display) {
        super(owner, display);
        this.owner = owner;
        // Keep the window available for touch and controller events, but never focus a chip
        // or slider when Android leaves touch mode on the first D-pad press.
        ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        decor.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int direction = switch (code) {
            case KEYCODE_DPAD_UP -> View.FOCUS_UP;
            case KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN;
            case KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT;
            case KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT;
            default -> 0;
        };
        if (direction == 0 && !KeyEvent.isGamepadButton(code) && code != KEYCODE_DPAD_CENTER
                && code != KEYCODE_ENTER && code != KEYCODE_MENU && code != KEYCODE_SPACE
                && code != KEYCODE_PAGE_UP && code != KEYCODE_PAGE_DOWN && code != KEYCODE_BACK) {
            return super.dispatchKeyEvent(event);
        }
        if (!owner.active || owner.second != this) return true;
        Dialog modal = owner.inputDialog();
        boolean handled = modal != null ? modal.dispatchKeyEvent(event) : owner.dispatchKeyEvent(event);
        // Direct dispatch skips the upper ViewRoot's fallback focus search. Reproduce it only
        // for menus and the shelf. Reading keys always belong to the reader's own mapping.
        if (!handled && direction != 0 && event.getAction() == ACTION_DOWN
                && (modal != null || owner.book == null)) {
            Window window = modal != null ? modal.getWindow() : owner.getWindow();
            View focus = window.getCurrentFocus();
            View next = focus != null ? focus.focusSearch(direction) : window.getDecorView();
            if (next != null) next.requestFocusFromTouch();
        }
        return true;
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            return super.dispatchGenericMotionEvent(event);
        }
        if (!owner.active || owner.second != this) return true;
        Dialog modal = owner.inputDialog();
        // For menus, let Android synthesize D-pad keys from unhandled joystick motion.
        return modal != null ? modal.dispatchGenericMotionEvent(event) : owner.dispatchGenericMotionEvent(event);
    }
}
