package com.kaiserdev.geminitrigger;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

/**
 * Built-in themed Android Keyboard (IME) for KaiAssist:
 * Russian (ЙЦУКЕН), English (QWERTY), Numbers, Symbols, Emoji & Anime Kaomoji,
 * Spacebar Cursor Trackpad, Clipboard Paste, and 6 matching themes (Liquid Glass, Anime, Sakura, Mecha, Shinobi, Photo).
 */
public final class KaiKeyboardService extends InputMethodService implements KaiKeyboardView.Listener {
    private KaiKeyboardView keyboardView;

    @Override public View onCreateInputView() {
        keyboardView = new KaiKeyboardView(this, false);
        keyboardView.setLayoutParams(new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        keyboardView.setListener(this);
        keyboardView.setOnApplyWindowInsetsListener((v, insets) -> {
            int bot = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            keyboardView.setBottomInsetPx(bot);
            return insets;
        });
        return keyboardView;
    }

    @Override public boolean onEvaluateInputViewShown() {
        super.onEvaluateInputViewShown();
        return true;
    }

    @Override public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (keyboardView == null) return;
        keyboardView.reloadPrefs();
        updateEnterLabel(info);
        updateAutoShift(info);
    }

    private void updateEnterLabel(EditorInfo info) {
        if (keyboardView == null) return;
        int action = info != null ? (info.imeOptions & EditorInfo.IME_MASK_ACTION) : EditorInfo.IME_ACTION_NONE;
        String lbl;
        switch (action) {
            case EditorInfo.IME_ACTION_SEARCH: lbl = "🔍"; break;
            case EditorInfo.IME_ACTION_SEND: lbl = "➤"; break;
            case EditorInfo.IME_ACTION_GO: lbl = "→"; break;
            case EditorInfo.IME_ACTION_NEXT: lbl = "⇥"; break;
            case EditorInfo.IME_ACTION_DONE: lbl = "✓"; break;
            default: lbl = "↵"; break;
        }
        keyboardView.setEnterLabel(lbl);
    }

    private void updateAutoShift(EditorInfo info) {
        if (keyboardView == null || info == null) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if ((info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) {
            int caps = ic.getCursorCapsMode(info.inputType);
            keyboardView.setAutoShift(caps != 0);
        } else {
            keyboardView.setAutoShift(false);
        }
    }

    @Override public void onText(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || text == null) return;
        ic.commitText(text, 1);
        updateAutoShift(getCurrentInputEditorInfo());
    }

    @Override public void onBackspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            ic.commitText("", 1);
        } else {
            ic.deleteSurroundingText(1, 0);
        }
        updateAutoShift(getCurrentInputEditorInfo());
    }

    @Override public void onEnter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        EditorInfo info = getCurrentInputEditorInfo();
        int action = info != null ? (info.imeOptions & EditorInfo.IME_MASK_ACTION) : EditorInfo.IME_ACTION_NONE;
        boolean noAction = info != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    @Override public void onMoveCursor(int delta) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int code = delta > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    @Override public void onPaste() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) {
                    CharSequence txt = clip.getItemAt(0).coerceToText(this);
                    if (txt != null && txt.length() > 0) ic.commitText(txt, 1);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override public void onOpenSettings() {
        try {
            Intent i = new Intent(this, PersonalizationActivity.class);
            i.putExtra(PersonalizationActivity.EXTRA_PAGE, PersonalizationActivity.KEYBOARD);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    @Override public void onShowImePicker() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        } catch (Throwable ignored) {}
    }

    @Override public void onHide() {
        requestHideSelf(0);
    }
}
